package com.jobhuntagent.app.llm;

import java.util.List;
import java.util.Set;

import com.jobhuntagent.app.settings.LlmSettings.Model;
import com.jobhuntagent.domain.LlmTask;

/** Chooses the models for a kind of task. */
public interface ModelRouter {

	/**
	 * The models to try, the best choice first, without {@code excluded}. Empty if there is none.
	 * With {@code webAccess}, only models that can search the web.
	 */
	List<Model> candidates(LlmTask task, boolean webAccess, Set<Model> excluded);

}
