package com.appresso.backend.push;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Notificaciones push (6.3.2, RF-35). El envío asíncrono usa el {@code @EnableAsync} de AuthConfig. */
@Configuration
@EnableConfigurationProperties(PushProperties.class)
public class PushConfig {
}
