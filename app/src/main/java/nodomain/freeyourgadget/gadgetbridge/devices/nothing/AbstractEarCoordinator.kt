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
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSpecificSettingsScreen
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.DeviceSettingsSpec
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.components.enumList
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.deviceSettings
import nodomain.freeyourgadget.gadgetbridge.devices.AbstractBLClassicDeviceCoordinator
import nodomain.freeyourgadget.gadgetbridge.devices.DeviceCoordinator
import nodomain.freeyourgadget.gadgetbridge.devices.nothing.prefs.NothingAudioMode
import nodomain.freeyourgadget.gadgetbridge.devices.nothing.prefs.NothingEqualizer
import nodomain.freeyourgadget.gadgetbridge.devices.nothing.prefs.NothingTapAction
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.BatteryConfig
import nodomain.freeyourgadget.gadgetbridge.service.DeviceSupport
import nodomain.freeyourgadget.gadgetbridge.service.devices.nothing.Ear1Support
import nodomain.freeyourgadget.gadgetbridge.service.devices.nothing.NothingBudsPreferences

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

    override fun getDeviceSettings(device: GBDevice): DeviceSettingsSpec {
        return deviceSettings {
            screen(
                key = "pref_screen_audio",
                title = R.string.pref_header_audio,
                icon = R.drawable.ic_music_note
            ) {
                if (supportsInEarDetection()) {
                    switchSetting(
                        key = "pref_nothing_inear_detection",
                        title = R.string.nothing_prefs_inear_title,
                        summary = R.string.nothing_prefs_inear_summary,
                        icon = R.drawable.ic_autoplay,
                        defaultValue = false,
                    )
                }
                enumList<NothingAudioMode>(
                    key = DeviceSettingsPreferenceConst.PREF_NOTHING_EAR1_AUDIOMODE,
                    title = R.string.nothing_prefs_audiomode_title,
                    icon = R.drawable.ic_auto_awesome,
                    defaultValue = NothingAudioMode.OFF,
                    filter = {
                        it !in setOfNotNull(
                            NothingAudioMode.ANCLIGHT.takeUnless { supportsLightAnc() },
                            NothingAudioMode.ANCMEDIUM.takeUnless { supportsMediumAnc() },
                            NothingAudioMode.ANCADAPTIVE.takeUnless { supportsAdaptiveAnc() },
                            NothingAudioMode.TRANSPARENCY.takeUnless { supportsTransparency() }
                        )
                    }
                )
                if (!equalizerPresets!!.isEmpty()) {
                    enumList<NothingEqualizer>(
                        key = DeviceSettingsPreferenceConst.PREF_HEADPHONES_EQUALIZER,
                        title = R.string.prefs_equalizer_preset,
                        icon = R.drawable.ic_equalizer,
                        defaultValue = NothingEqualizer.DIRAC,
                    )
                }
                if (supportsUltraBass()) {
                    switchSetting(
                        key = "pref_nothing_ultra_bass_enabled",
                        title = R.string.nothing_prefs_ultra_bass_title,
                        summary = R.string.nothing_prefs_ultra_bass_summary,
                        icon = R.drawable.ic_speaker,
                        defaultValue = false,
                    )
                    seekbar(
                        key = "pref_nothing_ultra_bass_level",
                        title = R.string.nothing_prefs_ultra_bass_level_title,
                        icon = R.drawable.ic_speaker,
                        max = 5, //min is clamped to 1 in encodeUltraBass() of Ear1Support.java, was previously set also in the layout file
                        defaultValue = 2,
                        showValue = true,
                        dependency = "pref_nothing_ultra_bass_enabled"
                    )
                }
                if (supportsSpatialAudio()) {
                    switchSetting(
                        key = "pref_nothing_spatial_audio",
                        title = R.string.nothing_prefs_spatial_audio_title,
                        summary = R.string.nothing_prefs_spatial_audio_summary,
                        icon = R.drawable.ic_surround,
                        defaultValue = false,
                    )
                }
            }
            xmlScreen(
                DeviceSpecificSettingsScreen.CALLS_AND_NOTIFICATIONS,
                R.xml.devicesettings_headphones,
                connectedOnly = false,
            )
            if (supportsLowLatency()) {
                xmlScreen(
                    DeviceSpecificSettingsScreen.CONNECTION,
                    R.xml.devicesettings_headphones_low_latency,
                    connectedOnly = false,
                )
            }
            if (supportsTouchOptions()) {
                screen(
                    key = "pref_screen_touch_options",
                    title = R.string.prefs_galaxy_touch_options,
                    icon = R.drawable.ic_touch
                ) {
                    category(
                        key = "oppo_touch_header_left",
                        title = R.string.left_earbud,
                    ) {
                        enumList<NothingTapAction>(
                            key = NothingBudsPreferences.PREF_CMF_BUDS_TOUCH__LEFT__TAP_2,
                            title = R.string.double_tap,
                            icon = R.drawable.ic_filter_2,
                            defaultValue = NothingTapAction.OFF,
                        )
                        enumList<NothingTapAction>(
                            key = NothingBudsPreferences.PREF_CMF_BUDS_TOUCH__LEFT__TAP_3,
                            title = R.string.triple_tap,
                            icon = R.drawable.ic_filter_3,
                            defaultValue = NothingTapAction.OFF,
                        )
                        enumList<NothingTapAction>(
                            key = NothingBudsPreferences.PREF_CMF_BUDS_TOUCH__LEFT__TAP_1_HOLD,
                            title = R.string.tap_and_hold,
                            icon = R.drawable.ic_horizontal_rule,
                            defaultValue = NothingTapAction.OFF,
                        )
                        enumList<NothingTapAction>(
                            key = NothingBudsPreferences.PREF_CMF_BUDS_TOUCH__LEFT__TAP_2_HOLD,
                            title = R.string.double_tap_and_hold,
                            icon = R.drawable.ic_double_tap_hold,
                            defaultValue = NothingTapAction.OFF,
                        )
                    }
                    category(
                        key = "oppo_touch_header_right",
                        title = R.string.right_earbud,
                    ) {
                        enumList<NothingTapAction>(
                            key = NothingBudsPreferences.PREF_CMF_BUDS_TOUCH__RIGHT__TAP_2,
                            title = R.string.double_tap,
                            icon = R.drawable.ic_filter_2,
                            defaultValue = NothingTapAction.OFF,
                        )
                        enumList<NothingTapAction>(
                            key = NothingBudsPreferences.PREF_CMF_BUDS_TOUCH__RIGHT__TAP_3,
                            title = R.string.triple_tap,
                            icon = R.drawable.ic_filter_3,
                            defaultValue = NothingTapAction.OFF,
                        )
                        enumList<NothingTapAction>(
                            key = NothingBudsPreferences.PREF_CMF_BUDS_TOUCH__RIGHT__TAP_1_HOLD,
                            title = R.string.tap_and_hold,
                            icon = R.drawable.ic_horizontal_rule,
                            defaultValue = NothingTapAction.OFF,
                        )
                        enumList<NothingTapAction>(
                            key = NothingBudsPreferences.PREF_CMF_BUDS_TOUCH__RIGHT__TAP_2_HOLD,
                            title = R.string.double_tap_and_hold,
                            icon = R.drawable.ic_double_tap_hold,
                            defaultValue = NothingTapAction.OFF,
                        )
                    }
                }
            }
        }
    }

    override fun getDefaultIconResource(): Int {
        return R.drawable.ic_device_nothingear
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
