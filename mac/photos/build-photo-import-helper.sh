#!/bin/sh
set -eu
cd "$(dirname "$0")"
umask 077
APP="out-data/LeeOS Photo Import.app"
test ! -e "$APP"
mkdir -p "$APP/Contents/MacOS"
cat > "$APP/Contents/Info.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict><key>CFBundleExecutable</key><string>LeeOSPhotoImport</string><key>CFBundleIdentifier</key><string>com.lee.rokidos.photoimport</string><key>CFBundleName</key><string>LeeOS Photo Import</string><key>CFBundlePackageType</key><string>APPL</string><key>CFBundleVersion</key><string>1</string><key>NSPhotoLibraryAddUsageDescription</key><string>將本人已配對的 LeeOS 原圖加入照片，保留原檔，不讀取照片資料庫。</string><key>LSUIElement</key><true/></dict></plist>
PLIST
swiftc -O -framework Photos -framework ImageIO PhotoImportHelper.swift -o "$APP/Contents/MacOS/LeeOSPhotoImport"
codesign --sign - --identifier com.lee.rokidos.photoimport "$APP"
codesign --verify --strict "$APP"
