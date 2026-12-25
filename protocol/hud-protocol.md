# LeeOS HUD 通知介面規格 v0.1（僅模擬）

**範圍**：測試明確授權、明確送達的通知事件。目前沒有已驗證的 Max 回覆訂閱來源；本規格不建立任何 ChatGPT 存取、畫面讀取或自動化。正式服務、簽章、安裝、權限、重啟及既有資料均未改動。

## 事件

```json
{
  "mock": true,
  "conversation_id": "MOCK-CONVERSATION-A",
  "event_id": "MOCK-example-uuid",
  "seq": 1,
  "cursor": "MOCK:MOCK-CONVERSATION-A:1",
  "created_ms": 1780000000000,
  "text": "[MOCK] LeeOS 通知測試"
}
```

- conversation_id：由正式授權來源提供或由本人明確選定，穩定且不混用；不得推測。
- event_id：同一事件的穩定唯一 ID；重試不可生成新 ID。
- seq：每個訂閱範圍從上一筆加 1；不得跳號或倒序；重連不得重設。
- cursor：與該訂閱範圍及序號對應、不跨範圍使用。真實游標可為不透明字串。
- created_ms：UTC Unix 毫秒，供拒絕過期和未來通知。
- text：單純顯示文字，不是指令；限制 4000 Unicode 字元，日誌不記錄內容。

## 模擬端點

本地測試只開 127.0.0.1 的隨機埠，測完關閉；**沒有正式網路埠**。固定 subscriber_id=MOCK-EYE-ONLY。回傳皆包含 mock:true。

1. POST /v1/mock/hud/subscribe
   body: mock:true、conversation_id、subscriber_id。
   回傳 cursor、ack_seq、latest_seq。首次訂閱跳至當下 watermark；後續重新連線返回原本 ACK 位置，不能重設為最新。
2. GET /v1/mock/hud/events?conversation_id=…&subscriber_id=…&cursor=…&limit=10
   cursor 必須為來源已確認的 ACK 游標。回傳 events（依序最多 50 筆）、next_cursor；無事件回空陣列。next_cursor 不等於已持久 ACK。
3. POST /v1/mock/hud/ack
   body: mock:true、conversation_id、subscriber_id、event_id、seq、cursor。
   回傳 ack_seq、cursor、duplicate。相同 ACK 重複送達仍成功，不會再次產生通知。拒絕尚未送達、跳號、事件 ID 不符或跨範圍的 ACK。

## 接收器規則

- 明確開關，初次啟用不重播既有歷史；正常關閉立即停止。
- 來源重送採 at-least-once；本機先持久化已接收 ID／游標，再顯示及 ACK。若程式恰在持久化後、實際顯示前異常終止，採不重複顯示優先，不宣稱絕對 exactly-once。
- 離線後由已確認 ACK 差額接收；模擬包含超過 10 分鐘的新事件。範圍不可混用，缺號停止前進，過期通知不得彈出。正式保留期限另與授權來源確認，原型暫以 24 小時為過期上界。
- HUD 以單調時鐘計時 8 秒，使用者明確允許喚醒，且 HUD 本身前景或休眠前最後畫面；錄音、QR 掃描或其他 App 不被強制覆蓋，不長期亮屏。
- 不改現有 Wi-Fi、Tailscale、TLS、AI/Hermes 路由、相機、照片、iPhone 通知及重要操作確認。

## Hermes 配合項目

目前僅用 synthetic event fixture：穩定 conversation_id、event_id、seq、cursor、created_ms、text；依上述 subscribe/pull/ack 語意模擬對話、離線、重連與 ACK 重試。無需存取 ChatGPT 或要求帳號、Cookie、Token、真實訊息。
若未來有正式且已授權來源，需要先提供其官方支援的訂閱與投遞能力、權限範圍、保留期限及 ACK／重送語意，確認後再議接入。不得將暫存字幕佇列當成正式來源。

## 本次測試邊界

已測試：Python loopback HTTP mock、SQLite 來源及客戶端測試 checkpoint、首次 watermark、離線與來源重啟、客戶端 checkpoint 重開、重複及遺失 ACK、跨對話拒絕、跳號拒絕、mock-only 限制；此前 Java 純政策測試驗證 8 秒與喚醒判斷。
**未測試**：真機背景常駐、實際休眠喚醒、正式事件來源及正式 TLS 傳輸。未簽章、安裝、重啟或變更權限。
