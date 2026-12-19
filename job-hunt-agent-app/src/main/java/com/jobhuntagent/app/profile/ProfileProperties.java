package com.jobhuntagent.app.profile;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code configDir} comes from PROFILE_CONFIG_DIR: the folder with the two YAML files. */
@ConfigurationProperties("app.profile")
record ProfileProperties(String configDir) {
}
