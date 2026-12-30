package com.jobhuntagent.domain;

/** Where a model runs: Claude through its command line, Ollama on this machine, or Gemini's free tier. */
public enum LlmProvider {
	CLAUDE, OLLAMA, GEMINI
}
