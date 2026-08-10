/*  Copyright (C) 2026 Gadgetbridge contributors

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.service.devices.zeblaze;

import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventBatteryInfo;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventVersionInfo;
import nodomain.freeyourgadget.gadgetbridge.devices.zeblaze.ZeblazeConstants;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.BatteryState;
import nodomain.freeyourgadget.gadgetbridge.service.btle.AbstractBTLESingleDeviceSupport;
import nodomain.freeyourgadget.gadgetbridge.service.btle.TransactionBuilder;

/**
 * Support for the Zeblaze Beyond 3 Pro's own "ZH_SDK" GATT protocol.
 *
 * The protocol is unencrypted and unauthenticated (no BLE pairing/bonding,
 * no application-layer crypto): every message, in either direction, goes
 * through the same four-frame handshake on one of two characteristics
 * ({@link ZeblazeConstants#UUID_CHARACTERISTIC_COMMAND_WRITE} for app-to-watch
 * commands, {@link ZeblazeConstants#UUID_CHARACTERISTIC_COMMAND_READ} for the
 * watch's responses) -- a 6-byte header frame announcing a chunk count, a
 * 6-byte ready-ack, N data chunks, then a 6-byte complete-ack. The reassembled
 * payload is itself a tiny ad-hoc protobuf message (varint + length-delimited
 * fields only). This is a clean-room reimplementation from a live capture of
 * the official app's own on-device plaintext debug log and BLE HCI trace
 * against a real device; see the sibling `zeblaze-ble` Python project's
 * `protocol.md` for the full field-by-field write-up this is based on.
 *
 * This initial implementation only performs GET_DEVICE_INFO, which is enough
 * to report firmware version and battery level -- activity/workout sync is
 * not implemented yet.
 */
public class Beyond3ProSupport extends AbstractBTLESingleDeviceSupport {
    private static final Logger LOG = LoggerFactory.getLogger(Beyond3ProSupport.class);

    private static final byte[] HEADER_PREFIX = {0x00, 0x00, 0x00, 0x00};
    private static final byte[] ACK_READY = {0x00, 0x00, 0x01, 0x01, 0x00, 0x00};
    private static final byte[] ACK_COMPLETE = {0x00, 0x00, 0x01, 0x00, 0x00, 0x00};

    private enum SendState {
        IDLE, AWAITING_READY_ACK, AWAITING_COMPLETE_ACK
    }

    private BluetoothGattCharacteristic commandReadCharacteristic;
    private BluetoothGattCharacteristic commandWriteCharacteristic;

    private SendState sendState = SendState.IDLE;
    private byte[] pendingOutgoingPayload;

    private boolean awaitingResponseChunks = false;
    private int expectedChunkCount;
    private final Map<Integer, byte[]> receivedChunks = new TreeMap<>();

    public Beyond3ProSupport() {
        super(LOG);
        addSupportedService(ZeblazeConstants.UUID_SERVICE_ZH_SDK);
    }

    @Override
    protected TransactionBuilder initializeDevice(TransactionBuilder builder) {
        builder.setDeviceState(GBDevice.State.INITIALIZING);

        commandReadCharacteristic = getCharacteristic(ZeblazeConstants.UUID_CHARACTERISTIC_COMMAND_READ);
        commandWriteCharacteristic = getCharacteristic(ZeblazeConstants.UUID_CHARACTERISTIC_COMMAND_WRITE);

        builder.notify(commandReadCharacteristic, true);
        builder.notify(commandWriteCharacteristic, true);

        sendCommand(builder, ZeblazeConstants.CMD_GET_DEVICE_INFO);

        return builder;
    }

    private void sendCommand(final TransactionBuilder builder, final int commandId) {
        pendingOutgoingPayload = encodeRequest(commandId);
        sendState = SendState.AWAITING_READY_ACK;
        builder.write(commandWriteCharacteristic, headerFrame(1));
    }

    @Override
    public boolean onCharacteristicChanged(final BluetoothGatt gatt,
                                            final BluetoothGattCharacteristic characteristic,
                                            final byte[] value) {
        if (super.onCharacteristicChanged(gatt, characteristic, value)) {
            return true;
        }

        final UUID characteristicUUID = characteristic.getUuid();
        if (ZeblazeConstants.UUID_CHARACTERISTIC_COMMAND_WRITE.equals(characteristicUUID)) {
            handleOutgoingAck(value);
            return true;
        } else if (ZeblazeConstants.UUID_CHARACTERISTIC_COMMAND_READ.equals(characteristicUUID)) {
            handleIncomingFrame(value);
            return true;
        }
        return false;
    }

    private void handleOutgoingAck(final byte[] value) {
        switch (sendState) {
            case AWAITING_READY_ACK: {
                if (!Arrays.equals(value, ACK_READY)) {
                    LOG.warn("Expected ready-ack, got {}", Arrays.toString(value));
                    return;
                }
                final TransactionBuilder builder = createTransactionBuilder("zeblaze send command chunk");
                builder.write(commandWriteCharacteristic, dataChunk(1, pendingOutgoingPayload));
                builder.queue();
                sendState = SendState.AWAITING_COMPLETE_ACK;
                break;
            }
            case AWAITING_COMPLETE_ACK:
                if (!Arrays.equals(value, ACK_COMPLETE)) {
                    LOG.warn("Expected complete-ack, got {}", Arrays.toString(value));
                    return;
                }
                sendState = SendState.IDLE;
                pendingOutgoingPayload = null;
                break;
            case IDLE:
            default:
                LOG.warn("Unexpected frame on command-write channel: {}", Arrays.toString(value));
        }
    }

    private void handleIncomingFrame(final byte[] value) {
        if (!awaitingResponseChunks) {
            if (!isHeaderFrame(value)) {
                LOG.warn("Expected header frame, got {}", Arrays.toString(value));
                return;
            }
            expectedChunkCount = chunkCountFromHeader(value);
            receivedChunks.clear();
            awaitingResponseChunks = true;
            final TransactionBuilder builder = createTransactionBuilder("zeblaze response ready-ack");
            builder.write(commandReadCharacteristic, ACK_READY);
            builder.queue();
            return;
        }

        final int index = value[0] & 0xFF;
        receivedChunks.put(index, Arrays.copyOfRange(value, 2, value.length));
        if (receivedChunks.size() < expectedChunkCount) {
            return;
        }

        final byte[] payload = reassembleChunks();
        awaitingResponseChunks = false;

        final TransactionBuilder builder = createTransactionBuilder("zeblaze response complete-ack");
        builder.write(commandReadCharacteristic, ACK_COMPLETE);
        builder.setDeviceState(GBDevice.State.INITIALIZED);
        builder.queue();

        handleDeviceInfoResponse(payload);
    }

    private byte[] reassembleChunks() {
        int totalLength = 0;
        for (final byte[] chunk : receivedChunks.values()) {
            totalLength += chunk.length;
        }
        final ByteBuffer buffer = ByteBuffer.allocate(totalLength);
        for (final byte[] chunk : receivedChunks.values()) {
            buffer.put(chunk);
        }
        return buffer.array();
    }

    private void handleDeviceInfoResponse(final byte[] payload) {
        final DeviceInfo info;
        try {
            info = parseDeviceInfo(payload);
        } catch (final RuntimeException e) {
            LOG.warn("Failed to parse GET_DEVICE_INFO response {}", Arrays.toString(payload), e);
            return;
        }

        final GBDeviceEventVersionInfo versionInfo = new GBDeviceEventVersionInfo();
        versionInfo.fwVersion = info.firmwareVersion;
        handleGBDeviceEvent(versionInfo);

        final GBDeviceEventBatteryInfo batteryInfo = new GBDeviceEventBatteryInfo();
        batteryInfo.level = info.batteryCapacity;
        // Only charge_status == 2 ("not charging") has been confirmed against a real
        // device so far -- see zeblaze-ble's protocol.md. Treat anything else as
        // charging rather than asserting an unconfirmed mapping.
        batteryInfo.state = info.batteryChargeStatus == 2 ? BatteryState.BATTERY_NORMAL : BatteryState.BATTERY_CHARGING;
        evaluateGBDeviceEvent(batteryInfo);
    }

    @Override
    public boolean useAutoConnect() {
        return true;
    }

    // ---- ZH_SDK chunked-transport framing ----

    private static byte[] headerFrame(final int chunkCount) {
        return new byte[]{0x00, 0x00, 0x00, 0x00, (byte) (chunkCount & 0xFF), (byte) ((chunkCount >> 8) & 0xFF)};
    }

    private static boolean isHeaderFrame(final byte[] frame) {
        return frame.length == 6
                && frame[0] == HEADER_PREFIX[0] && frame[1] == HEADER_PREFIX[1]
                && frame[2] == HEADER_PREFIX[2] && frame[3] == HEADER_PREFIX[3];
    }

    private static int chunkCountFromHeader(final byte[] frame) {
        return (frame[4] & 0xFF) | ((frame[5] & 0xFF) << 8);
    }

    private static byte[] dataChunk(final int index, final byte[] payload) {
        final byte[] out = new byte[2 + payload.length];
        out[0] = (byte) index;
        out[1] = 0x00;
        System.arraycopy(payload, 0, out, 2, payload.length);
        return out;
    }

    // ---- Minimal ad-hoc protobuf codec (varint + length-delimited fields only) ----

    private static byte[] encodeVarint(long value) {
        if (value < 0) {
            throw new IllegalArgumentException("varint must be non-negative");
        }
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        while (true) {
            final int b = (int) (value & 0x7F);
            value >>>= 7;
            if (value != 0) {
                out.write(b | 0x80);
            } else {
                out.write(b);
                return out.toByteArray();
            }
        }
    }

    private static byte[] encodeFieldVarint(final int fieldNumber, final long value) {
        final byte[] tag = encodeVarint((long) fieldNumber << 3);
        final byte[] val = encodeVarint(value);
        final byte[] out = new byte[tag.length + val.length];
        System.arraycopy(tag, 0, out, 0, tag.length);
        System.arraycopy(val, 0, out, tag.length, val.length);
        return out;
    }

    private static byte[] encodeRequest(final int commandId) {
        return encodeFieldVarint(1, commandId);
    }

    private static long[] readVarint(final byte[] data, final int offset) {
        long result = 0;
        int shift = 0;
        int pos = offset;
        while (true) {
            final byte b = data[pos++];
            result |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return new long[]{result, pos};
            }
            shift += 7;
        }
    }

    private static Map<Integer, List<Object>> decodeProtobuf(final byte[] data) {
        final Map<Integer, List<Object>> fields = new HashMap<>();
        int offset = 0;
        while (offset < data.length) {
            final long[] tagRes = readVarint(data, offset);
            final long tag = tagRes[0];
            offset = (int) tagRes[1];
            final int fieldNumber = (int) (tag >> 3);
            final int wireType = (int) (tag & 0x07);
            final Object value;
            if (wireType == 0) {
                final long[] res = readVarint(data, offset);
                value = res[0];
                offset = (int) res[1];
            } else if (wireType == 2) {
                final long[] lenRes = readVarint(data, offset);
                final int length = (int) lenRes[0];
                offset = (int) lenRes[1];
                value = Arrays.copyOfRange(data, offset, offset + length);
                offset += length;
            } else {
                throw new IllegalArgumentException("unsupported protobuf wire type " + wireType);
            }
            fields.computeIfAbsent(fieldNumber, k -> new ArrayList<>()).add(value);
        }
        return fields;
    }

    private static byte[] bytesField(final Map<Integer, List<Object>> fields, final int number) {
        return (byte[]) fields.get(number).get(0);
    }

    private static long intField(final Map<Integer, List<Object>> fields, final int number) {
        return (Long) fields.get(number).get(0);
    }

    private static String stringField(final Map<Integer, List<Object>> fields, final int number) {
        return new String(bytesField(fields, number), StandardCharsets.UTF_8);
    }

    private static final class DeviceInfo {
        final String firmwareVersion;
        final int batteryCapacity;
        final int batteryChargeStatus;

        private DeviceInfo(final String firmwareVersion, final int batteryCapacity, final int batteryChargeStatus) {
            this.firmwareVersion = firmwareVersion;
            this.batteryCapacity = batteryCapacity;
            this.batteryChargeStatus = batteryChargeStatus;
        }
    }

    /**
     * Parses a GET_DEVICE_INFO (command id 32) response payload.
     *
     * Field layout: {@code {1: command_id, 4: {1: {1: firmware_version,
     * 2: equipment_number, 3: mac, 4: serial_number, 5: {1: capacity,
     * 2: charge_status}, ...}}}} -- note the extra single-field wrapper at
     * field 4, one level deeper than the actual device-info message. Only
     * firmware_version and the battery sub-message are used here.
     */
    private static DeviceInfo parseDeviceInfo(final byte[] payload) {
        final Map<Integer, List<Object>> fields = decodeProtobuf(payload);
        final Map<Integer, List<Object>> wrapper = decodeProtobuf(bytesField(fields, 4));
        final Map<Integer, List<Object>> device = decodeProtobuf(bytesField(wrapper, 1));
        final Map<Integer, List<Object>> battery = decodeProtobuf(bytesField(device, 5));
        return new DeviceInfo(
                stringField(device, 1),
                (int) intField(battery, 1),
                (int) intField(battery, 2)
        );
    }
}
