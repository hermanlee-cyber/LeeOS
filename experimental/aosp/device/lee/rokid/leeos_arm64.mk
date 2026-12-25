# AOSP Android 12.1 API 32 GSI; only generated system image is a hardware test candidate.
$(call inherit-product, $(SRC_TARGET_DIR)/product/aosp_arm64.mk)
# aosp_arm64.mk enables these settings only for its exact product name.
$(call inherit-product, $(SRC_TARGET_DIR)/product/gsi_release.mk)
PRODUCT_NAME := leeos_arm64
PRODUCT_DEVICE := generic_arm64
PRODUCT_BRAND := LeeOS
PRODUCT_MODEL := LeeOS on Rokid Glasses
PRODUCT_MANUFACTURER := LeeOS
PRODUCT_ENFORCE_ARTIFACT_PATH_REQUIREMENTS := relaxed
PRODUCT_PACKAGES += LeeOSHome
PRODUCT_COPY_FILES += \
    device/lee/rokid/assets/bootanimation.zip:$(TARGET_COPY_OUT_PRODUCT)/media/bootanimation.zip \
    device/lee/rokid/assets/bootanimation.zip:$(TARGET_COPY_OUT_PRODUCT)/media/bootanimation-dark.zip \
    device/lee/rokid/assets/leeos.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/preferred-apps/leeos.xml
# Keep AOSP settings/SystemUI and fallback Launcher3 for diagnostics. The HOME role
# patch chooses the preloaded LeeOS system app for a fresh user, not a user override.
