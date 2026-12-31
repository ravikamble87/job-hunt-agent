package com.jobhuntagent.app.llm;

import com.jobhuntagent.app.settings.LlmSettings;

/** What a model said, and which one it was. */
public record ModelAnswer(String text, LlmSettings.Model model) {
}
