package com.jobhuntagent.app.llm;

import java.math.BigDecimal;

/** {@code costUsd} is an estimate at list prices; a subscription or a local model costs nothing extra. */
record LlmReply(String text, int inputTokens, int outputTokens, BigDecimal costUsd) {
}
