package org.zexnocs.teanekocore.api_response.api;

/**
 * HTTP 连通性探测的响应头摘要，不包含地址、凭据、响应头或正文。
 * <br>2026/11/10：记录收到的实际状态和从发起到收到响应头的耗时。
 *
 * @param statusCode 实际 HTTP 状态码，错误状态仍证明收到 HTTP 响应
 * @param elapsedMillis 请求至响应头的耗时，包含实际连接建立或连接池等待
 * @author zExNocs
 * @date 2026/11/10
 * @since 4.9.1-l
 * @version 4.9.1-l
 */
public record APIHeadResult(int statusCode, long elapsedMillis) {}
