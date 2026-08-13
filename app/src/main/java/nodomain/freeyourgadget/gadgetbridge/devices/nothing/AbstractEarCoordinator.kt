/*  Copyright (C) 2024 José Rebelo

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
package nodomain.freeyourgadget.gadgetbridge.devices.nothing

import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSpecificSettings
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSpecificSettingsCustomizer
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSpecificSettingsScreen
import nodomain.freeyourgadget.gadgetbridge.devices.AbstractBLClassicDeviceCoordinator
import nodomain.freeyourgadget.gadgetbridge.devices.DeviceCoordinator
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.BatteryConfig
import nodomain.freeyourgadget.gadgetbridge.service.DeviceSupport
import nodomain.freeyourgadget.gadgetbridge.service.devices.nothing.Ear1Support

abstract class AbstractEarCoordinator : AbstractBLClassicDeviceCoordinator() {
    override fun getManufacturer(): String {
        return "Nothing"
    }

    override fun supportsFindDevice(device: GBDevice): Boolean {
        return true
    }

    override fun getDeviceKind(device: GBDevice): DeviceCoordinator.DeviceKind {
        return DeviceCoordinator.DeviceKind.EARBUDS
    }

    override fun getBatteryCount(device: GBDevice): Int {
        return 3
    }

    override fun getBatteryConfig(device: GBDevice): Array<BatteryConfig> {
        val battery1 = BatteryConfig(0, R.drawable.ic_tws_case, R.string.battery_case)
        val battery2 = BatteryConfig(1, R.drawable.ic_nothing_ear_l, R.string.left_earbud)
        val battery3 = BatteryConfig(2, R.drawable.ic_nothing_ear_r, R.string.right_earbud)
        return arrayOf<BatteryConfig>(battery1, battery2, battery3)
    }

    override fun getDeviceSupportClass(device: GBDevice): Class<out DeviceSupport> {
        return Ear1Support::class.java
    }

    override fun getDeviceSpecificSettings(device: GBDevice): DeviceSpecificSettings? {
        val deviceSpecificSettings = DeviceSpecificSettings()
        val audio = deviceSpecificSettings.addRootScreen(DeviceSpecificSettingsScreen.AUDIO)
        audio.add(R.xml.devicesettings_nothing_ear1)
        if (!this.equalizerPresets!!.isEmpty()) {
            audio.add(R.xml.devicesettings_nothing_equalizer)
        }
        if (supportsUltraBass()) {
            audio.add(R.xml.devicesettings_nothing_ultra_bass)
        }
        if (supportsTouchOptions()) {
            val touchOptions =
                deviceSpecificSettings.addRootScreen(DeviceSpecificSettingsScreen.TOUCH_OPTIONS)
            touchOptions.add(R.xml.devicesettings_cmf_buds_touch_options)
        }
        if (supportsSpatialAudio()) {
            audio.add(R.xml.devicesettings_nothing_spatial_audio)
        }
        if (supportsLowLatency()) {
            val connection =
                deviceSpecificSettings.addRootScreen(DeviceSpecificSettingsScreen.CONNECTION)
            connection.add(R.xml.devicesettings_headphones_low_latency)
        }
        val callsAndNotif =
            deviceSpecificSettings.addRootScreen(DeviceSpecificSettingsScreen.CALLS_AND_NOTIFICATIONS)
        callsAndNotif.add(R.xml.devicesettings_headphones)
        return deviceSpecificSettings
    }

    override fun getDefaultIconResource(): Int {
        return R.drawable.ic_device_nothingear
    }

    override fun getDeviceSpecificSettingsCustomizer(device: GBDevice): DeviceSpecificSettingsCustomizer? {
        return EarSettingsCustomizer()
    }

    abstract fun incrementCounter(): Boolean

    open fun supportsInEarDetection(): Boolean {
        return true
    }

    abstract fun supportsLightAnc(): Boolean

    abstract fun supportsTransparency(): Boolean

    abstract fun supportsAdaptiveAnc(): Boolean

    abstract fun supportsMediumAnc(): Boolean

    open fun supportsLowLatency(): Boolean {
        return false
    }

    open val equalizerPresets: MutableList<NothingEqualizer?>?
        get() = mutableListOf<NothingEqualizer?>()

    open fun supportsUltraBass(): Boolean {
        return false
    }

    open fun supportsTouchOptions(): Boolean {
        return false
    }

    open fun supportsSpatialAudio(): Boolean {
        return false
    }
}
