# Hermes 端整合（協作版）
現場的 Hermes Agent 安裝、帳號授權、個人 profile、各裝置端憑證及實際對話不屬於分享原始碼。此目錄提供獨立的介面參考實作與合成測試；並非私用 gateway 的完整部署副本。
- `mac/shortcut/voice_entry.py`：現有 AIUI shortcut HTTPS 服務程式的匿名化原始碼，包含握手、語音轉錄、Hermes 文字提交、一次性交棒。
- `protocol/hud-protocol.md`、`protocol/mock/`：跨裝置 HUD 事件、游標、去重、ACK 與離線補傳的介面和測試。
- `android/`：眼鏡 APK（完整的現行 Java 原始碼）、直接 AI 客戶端、HUD 背景接收、照片上傳。
- `reference_adapter.py`：可對接的最小 Hermes 文字請求格式，預設僅合成回覆；可將經本人批准的正常 Hermes 安裝包裝成 callback。不得把此 mock 宣稱為正式 Max 事件來源。
原始的路由、桌面對話讀取、登入／訂閱狀態與電腦操作設定未放入 GitHub；各個協作者須用自己的帳號與權限。重要操作應保留確認，不應透過中繼任意執行 Shell 或關閉確認。

- `speech_transcribe.py` 是從現行 Hermes 端中繼抽出的本機語音轉錄純程式邏輯（已移除機器專屬位置）；模型與 FFmpeg／Whisper 執行檔由協作者自己設定。
- 官方 Hermes：<https://hermes-agent.nousresearch.com/>。請依當前官方文件設定各自的 provider 與專用 profile。


## 目前使用的送出即結束模式
私有 gateway 收到經驗證的語音 POST /voice，slackOnly=true 且 followHud=false。
本機轉錄後交由本人配置的 provider 執行一次送出；只在已成功執行送出動作時回傳 HTTP 200：

    {"answer":"__LEE_MAX_SENT_SLACK__","provider":"max-relay-submitted","model":"Max","submitted":true}

ACK 不保證 AI 已回答；後續答案由本人設定的 Slack 私訊（及眼鏡原廠通知）傳遞。
失敗不得偽造 ACK，也不自動重發已可能送出的問題。保留請求 UUID、驗證 TLS / bearer、控制重複提交。明確「問 Hermes」及文字詢問可維持原有回答路徑。正式的 Max 回覆 API 未確認存在；本 repo 只有安全的 provider callback reference，預設不連真正助理。
