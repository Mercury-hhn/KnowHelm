// NOTE: 统一 WebSocket 入口，避免 hooks/composables 重复实现导致行为分裂。
// 以 `src/hooks/useWebSocket.js` 为真值实现（包含鉴权头、离线补发与已读同步）。

export { useWebSocket } from "../hooks/useWebSocket";
export { default } from "../hooks/useWebSocket";
