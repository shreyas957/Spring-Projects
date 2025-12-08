package com.shreyas.conditional;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.stereotype.Component;

@Component
public class ConditionalExample {

    @Bean
    @Conditional(MyCondition.class)
    public String mtBean() {
        return "Testing conditional annotation";
    }
}

class MyCondition implements Condition {
    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {

        // We can write more strong logic which can not be done with other annotations.
        // such as system state, or file checking, etc.
        Environment environment = context.getEnvironment();
        String[] activeProfiles = environment.getActiveProfiles();
        if (activeProfiles.length == 0) {
            return false;
        }
        String activeProfile = activeProfiles[0];
        return activeProfile.equals("Dev");
    }
}
