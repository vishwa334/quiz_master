package com.project.quizmasterbackend.email;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** The annotated provider bean is created only when every named property has a non-blank value. */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Conditional(RequiresSettings.OnSettings.class)
public @interface RequiresSettings {

    String[] value();

    class OnSettings implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            var attributes = metadata.getAnnotationAttributes(RequiresSettings.class.getName());
            if (attributes == null) return true;
            for (String name : (String[]) attributes.get("value")) {
                if (!StringUtils.hasText(context.getEnvironment().getProperty(name))) return false;
            }
            return true;
        }
    }
}
