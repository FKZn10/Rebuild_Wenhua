/**
 * Node 内置模块浏览器端空垫片（dev / build 共用）。
 *
 * 背景：以下库会在浏览器端引用 node 的 stream：
 * - jszip@3.10.2 `lib/support.js`：`!!require("readable-stream").Readable`（探测 node 流能力，
 *   browser 字段把 readable-stream 指向 readable-stream-browser.js，其内部又是 require("stream")）；
 * - htmlparser2 `lib/WritableStream.js`：`require("readable-stream").Writable`
 *   （其 browser 字段本就声明 `"readable-stream": false`，即浏览器端应为空模块）；
 * - xlsx-js-style dist shim：检测到 `__require` 后取 `stream.Readable` 注册 SheetJS 流支持。
 *
 * Vite dev 会把 node 内置模块 externalize 成 Proxy，每次属性访问都 console.error 一条
 * "Module \"stream\" has been externalized for browser compatibility"；
 * 而 vite build 的产物本就是空对象（见 dist/assets/__vite-browser-external-*.js：`t.exports={}`），
 * 两者对上述探测的结果完全一致（`.Readable` 均为 undefined → 走浏览器 Blob/ArrayBuffer 通道）。
 *
 * 因此显式把 `stream` / `readable-stream` 别名到本空模块：行为与生产构建对齐，仅消除 dev 噪音。
 */
module.exports = {};
