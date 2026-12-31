package com.arjun.hotdrop_backend.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Applies distributed rate limiting to a controller method via {@code RateLimitAspect}.
 * When {@code failOpen} is true, requests proceed if Redis is unavailable.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RateLimited {
    int capacity() default 10;
    int refillTokens() default 10;
    int refillDurationSeconds() default 60;
    boolean failOpen() default false;
}
