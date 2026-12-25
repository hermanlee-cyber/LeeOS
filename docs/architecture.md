# 架構及開發觀察
```mermaid
flowchart LR
  user["眼鏡：雙指或長按"] --> aiui["AIUI 快捷"]
  user --> native["LeeOS APK"]
  aiui -->|"HTTPS 9445"| shortcut["語音轉錄 / 一次性交棒"]
  native -->|"TLS 8766"| gateway["私人 AI gateway"]
  shortcut --> gateway
  shortcut -->|"短效交棒 / 回前景才聆聽"| native
  gateway --> hermes["Hermes 個人 Agent"]
  hermes --> hud["通知事件佇列 / ACK"]
  hud --> native
  camera["原廠相機"] --> media["MediaStore：待確認來源"]
  media -->|"啟用後新 JPEG / TLS 9444"| photo["Mac 原檔收件 / SHA256"]
  photo --> photos["Apple Photos / iCloud"]
  photos --> phone["iPhone"]
```
注意：圖中的 Hermes → 通知是目標介面。正式 Max 回覆事件來源仍沒有可驗證的官方訂閱；現場私人對話來源不包含於此 repository。合成規格與實作不代表已證實跨裝置完整同步。
 
## 目前驗證邊界
- AOSP + 原廠 vendor 驅動：探索過獨立 DSU，但硬體相容性不完整；可切換的原廠首頁 + LeeOS APK 更實用。
- 已使用 Wi-Fi/Tailscale 私人加密連線與本機語音轉錄；過去測到過 20–30 秒延遲，提前交棒可以改善等待畫面，不代表模型回覆變快。
- 使用原廠相機的畫質優先。只從已確認相機來源的新照片同步，禁止回放相簿或讀取其他 App 資料。
- AIUI 原廠宿主可能保持在前景，造成快捷離開後殘留畫面。眼鏡接到 Mac 後的實測才能確認是否能交棒。
- 應保持原廠資料、配對、相機與 Siri；一般更新只用 APK，不刷機、不刪資料。
 
## 討論優先順序
1. 官方的 native launch / deep link 或真正前景 handoff。
2. 經授權的低延遲、可恢復事件來源。
3. 原廠照片公開儲存與原圖快傳；電力、休眠、斷線的平衡。
