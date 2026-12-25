# LeeOS — Rokid Glasses 個人 AI 助理（協作研究版）
目標：保留原廠眼鏡相機、藍牙耳機、Siri 的體驗，加入可獨立呼叫個人 AI 助理、低延遲語音輸入、眼鏡下方 HUD 回覆和相片原檔同步。這是使用者自製的研究專案，不是 Rokid 或任何 AI 服務的官方軟體。

## 目前狀況（v0.4.44 原始碼候選）
- 保留原廠 Android 12 系統與硬體服務，LeeOS 為可切換的 APK 首頁，而非永久替換韌體。
- 先前真機使用 LeeOS 語音提問、中繼回覆；原廠首頁／LeeOS 切換已成功。
- 已完成候選編譯：首頁橫式下移、MAX 回覆四行翻頁、自製相機／藍牙／iPhone 通知移除、AIUI 交棒給原生聆聽。
- 原廠相機自動傳原圖的 v0.4.44 尚未安裝；相機來源 owner/path 必須實機確認，預設關閉。交棒也需實機驗證：原廠 AI 外層畫面若不釋放前景，不能直接啟動聆聽。
- 完整自製 AOSP/DSU 路線為早期探索，原廠硬體 HAL 相容性仍是限制。請勿直接刷入未知映像。

## 專案結構
| 目錄 | 用途 |
|---|---|
| `android/` | 最新候選 LeeOS APK Java、AndroidManifest、資源、單元測試、建置腳本 |
| `aiui/` | Rokid AIUI 快捷的 Ink/JS 原始碼；同原專案邏輯，匿名化位址 |
| `mac/shortcut/` | HTTPS 快捷中繼、語音轉錄與一次性接力、macOS Keychain helper 原始碼 |
| `mac/hermes/` | Hermes 端對接說明及獨立 reference adapter（mock 預設） |
| `mac/photos/` | Wi-Fi/Tailscale 原檔接收、照片雜湊驗證、Apple Photos 匯入 helper、合成測試 |
| `protocol/` | HUD 通知介面規格、合成事件服務與 ACK 重播測試 |
| `experimental/aosp/` | 早期 AOSP 產品層與 patch，僅供研究，不是可刷映像 |
| `docs/` | 架構、目前阻礙與討論議題 |

## 建置 APK
需求：JDK 17、Android SDK platform 35、build-tools 36.0.0、ZXing core 3.5.3（Apache-2.0，從 Maven Central 取得）。
```sh
cd android
mkdir -p libs
curl -fL https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar -o libs/zxing-core-3.5.3.jar
export ANDROID_SDK_ROOT="$HOME/Library/Android/sdk"
bash build-mac.sh
```
產物為未簽章 APK，僅用於合法自有裝置上的開發；不包含原使用者簽章。預設網路端點使用 RFC 5737 文件用 IP 和 `leeos.example.invalid`，不可直接連線。詳見 [部署邊界](docs/configuration.md)。

## 有待討論
1. AIUI 是否有受官方支援的 Native App / Intent 入口，能省去原廠 AI 外層頁面？
2. 跨裝置事件能否使用正式的回覆訂閱介面，而不是依賴畫面同步？
3. 原廠相機是否發布新照片到 MediaStore（確定 owner/path），以保留原圖和 EXIF？
4. 眼鏡息屏時，如何在符合 Android 電源與前景限制的前提下維持低延遲又省電？
5. 如何用正式的個人 Agent API 或可替換的 adapter，保留本人授權且重要操作須確認？

這是分享給協作者的清理版本：不包含私人配對碼、TLS/簽章私鑰、個人登入狀態、對話、照片、原廠韌體、模型權重、私人實際主機位址及已編譯的 APK/DSU 映像。未設定公開授權條款；請勿擅自散布。

## 協作版本驗證
- 匿名化版本的 Android APK 建置通過（SDK 35）；未裝入眼鏡。
- 12 項離線 Python 測試通過（快捷、Hermes 參考 adapter、相片接收／匯入、HUD mock）。
- 來源碼已過檢查，排除私人憑證／位址、原廠映像及二進位產物。
