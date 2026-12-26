# 架構及開發觀察

眼鏡語音 → LeeOS APK → 私人 TLS (8766) → Mac 語音轉錄／中繼 → 個人 AI / Hermes → Slack 私訊 → iPhone 通知 → Rokid 原廠通知。
Mac 中繼另向 LeeOS 傳回送出 ACK，眼鏡確認後熄屏。

原廠相機 → MediaStore 已核對來源 → 私人 TLS (9444) → Mac 收件／SHA-256 → Apple Photos／iCloud。

- v0.4.58 現場採用 Slack 通知，不再等待或讀取 MAX 回覆來控制聆聽畫面。參考 adapter 只展示送出 ACK 合約，不含實際私人助理、帳號、操作腳本或憑證。
- AIUI shortcut 及 HUD 事件規格仍作為獨立研究選項，並非目前日常回覆的必要元件。沒有已驗證通用 Max 訂閱 API；Slack 原廠通知長度也有限。
- 維持原廠 HOME 與硬體服務；LeeOS 以獨立 APK 啟動。AOSP/DSU 凍結，避免為通知或拍攝破壞原廠 HAL。
- 已驗證 JPEG/MP4 原檔同步、SHA-256 去重及相簿匯入。私人網路中斷時保留原圖在裝置；復線後補送。未授權舊相簿不會整批上傳。
- 專用 VPN 與媒體服務需背景存活；電池最佳化例外不是永久不斷線的保證，網路復原仍是後續議題。
