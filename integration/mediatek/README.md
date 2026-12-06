# MediaTek Integration Guide for BakeliteDolby (Dolby Atmos)

`BakeliteDolby` auto-detects the active Dolby AudioEffect backend at runtime via `AudioEffect.queryEffects()`:

1. **Dolby DMS / CPDP (`9d4921da-8225-4f29-aefa-39537a04bcaa`)** — full DSP feature set (20-band GEQ, IEQ, Volume Leveler, Dialogue Enhancer, Headphone/Speaker Virtualizers, Stereo Widening, Bass/Mid/Treble).
2. **Samsung Native DAX3 SW (`6ab06da4-c516-4611-8166-452799218539`) + Companion `DynamicsProcessing` 20-band EQ** — works directly with stock Samsung MediaTek `libswdap.so` (`DAX3_S_3.9.0.0_r2`) and stock `dax-default.xml` on 32-bit or 64-bit audio HALs.

---

## Path 1: 64-bit MediaTek Audio HAL + `hardware/dolby` (Dolby DMS SW-DAP)

Use this on MediaTek devices running `android.hardware.audio.service_64b` (or AIDL 64-bit audio HAL):

1. Ensure the device uses 64-bit audio HAL (`android.hardware.audio.service_64b`) and 64-bit `soundfx` libraries (if `libaudiopreprocessing_mtk.so` is 32-bit only, switch `audio_effects.xml` to AOSP `libaudiopreprocessing.so`).
2. Add `hardware/dolby` (`USE_HWDAP := false`) and `BakeliteDolby` (`BakeliteDolby` overrides `LunarisDolby` automatically):
   ```makefile
   USE_HWDAP := false
   $(call inherit-product-if-exists, hardware/dolby/dolby.mk)
   PRODUCT_PACKAGES += BakeliteDolby
   ```
3. Make sure `BoardConfig.mk` appends rather than overwrites the VINTF compatibility matrix:
   ```makefile
   DEVICE_FRAMEWORK_COMPATIBILITY_MATRIX_FILE += ...
   ```
4. Register `dap` (and optionally `dlb_music_listener`) in `vendor/etc/audio_effects.xml`:
   ```xml
   <libraries>
       <library name="dap" path="libswdap.so"/>
       <library name="dlb_music_listener" path="libdlbvol.so"/>
   </libraries>
   <effects>
       <effect name="dap" library="dap" uuid="9d4921da-8225-4f29-aefa-39537a04bcaa"/>
       <effect name="dlb_music_listener" library="dlb_music_listener" uuid="40f66c8b-5aa5-4345-8919-53ec431aaa98"/>
   </effects>
   ```
5. Add MediaTek SELinux rules in `sepolicy/vendor/`:
   - `property.te`:
     ```te
     vendor_restricted_prop(vendor_audio_prop)
     ```
   - `hal_dms_default.te`:
     ```te
     set_prop(hal_dms_default, vendor_mtk_audio_prop)
     ```

---

## Path 2: 32-bit MediaTek Audio HAL + Stock Samsung DAX3 (`libswdap.so`)

Use this on Samsung MediaTek devices (e.g. Galaxy A32 4G `mt6768-common`) when keeping the stock 32-bit `android.hardware.audio.service` and stock vendor `libswdap.so` + `dax-default.xml`:

1. Add `libxml2.vendor` (required by `libprofileparamstorage.so`) and `BakeliteDolby` to `PRODUCT_PACKAGES`:
   ```makefile
   PRODUCT_PACKAGES += \
       libxml2.vendor \
       BakeliteDolby
   ```
2. Register stock Samsung `libswdap.so` in `vendor/etc/audio_effects.xml`:
   ```xml
   <libraries>
       <library name="dap" path="libswdap.so"/>
   </libraries>
   <effects>
       <effect name="dap" library="dap" uuid="6ab06da4-c516-4611-8166-452799218539"/>
   </effects>
   ```
3. Keep `dynamics_processing` (`libdynproc.so`) registered in `audio_effects.xml` so the companion 20-band EQ + protective Limiter attaches on session `0`.
