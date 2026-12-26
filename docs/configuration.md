# 私有部署設定與安全邊界
- `192.0.2.10` 為 Mac 專用 VPN IP 範例、`192.0.2.20` 為眼鏡 IP 範例；`198.51.100.10` 為 LAN 範例；`leeos.example.invalid` 為 shortcut 的 HTTPS 主機範例。實際部署須替換所有對應客戶端組態，限定本人裝置，不開公網。
- 8766：已授權私人 AI gateway；8767：Mac 本機語音辨識；9445：AIUI shortcut TLS 入口；9444：照片獨立 TLS 接收器。這些不是第三方官方 API。
- Native AI 配對、AIUI shortcut 配對、照片配對分開。憑證／token 請使用自己的專用金鑰並保存在 OS Keychain/Keystore 或受限目錄，不提交 GitHub。
- Android 私人 CA 公開證書需由本人部署至 `android/app/src/main/res/raw/leeos_ai_cert.pem`；缺失時直接 AI/keepalive 會拒絕連線。Mac shortcut 需提供本地 `owner-relay-ca.pem`。不得停用 TLS 驗證。
- Mac shortcut 的 Swift helper 可使用 `swiftc shortcut-keychain.swift -o shortcut-keychain` 和 `swiftc trad_zh.swift -o trad_zh` 自行編譯；模型路徑與 whisper-cli 由各協作者設定。
- Photos 路線需要自行把匿名化 `/path/to/private` 與 inbox 設為同一個私有磁碟／目錄，並由本人授予 Photos add-only 權限。只匯入正式配對的本人原圖，mock/正式資料分開。
- `StockPhotoScope.java` 的原廠 owner/path 初始為空，請先用自有眼鏡的一張明確測試照片核對 MediaStore metadata；不要填寬鬆的通配路徑。不能讀取原廠私有儲存時保留官方匯入路徑。
- AIUI `window.close()` 只能請求關閉自身 Agent。不能以任意 Shell/ADB 指令代替受支援的應用切換。真正是否恢復原廠宿主前景需實機測試。
- Hermes reference adapter 預設合成，實際個人電腦操作保持本人授權與重要操作確認。正式 MAX 回覆事件來源尚無可驗證的通用接口。


## v0.4.58 部署與背景同步
- 使用者手動設定 Tailscale 永久連線，保留一般網路（不要開啟封鎖沒有 VPN 的連線）；針對 LeeOS 與 Tailscale 解除電池最佳化。勿改原廠硬體服務。此設定可能增加耗電，可從 Android VPN 與電池設定撤回。
- 語音錄音完成後送出 ACK 才能退出及熄屏。需本人開啟 LeeOS 熄屏服務，未授權時只回首頁，不開啟其他權限。不在背景或其他 App 前景強制鎖屏。
- 原廠照片預設停用；只有核對 MediaStore 的 owner/path 後才填入實際來源。影片具有獨立開關，包含明確授權的最近一段與後續新影片。JPEG 32 MiB、MP4 512 MiB，保留原檔，不刪除來源。
- 私有 Mac 中繼與 Slack 連線需本人另行配置。參考 adapter 的 submit-only 回執只代表已執行送出動作；Slack 回覆才表示個人助理已應答。舊 HUD /v1/hud 路徑不在此部署中。不可直接將原始生產資料或憑證上傳到此 repo。
