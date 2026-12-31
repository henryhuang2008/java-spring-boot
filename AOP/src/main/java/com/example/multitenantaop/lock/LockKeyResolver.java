package com.example.multitenantaop.lock;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.SimpleEvaluationContext;
import org.springframework.stereotype.Component;

@Component
public class LockKeyResolver {
    private static final Pattern VARIABLES = Pattern.compile("#([A-Za-z_][A-Za-z0-9_]*)");
    private final SpelExpressionParser parser = new SpelExpressionParser();
    private final DefaultParameterNameDiscoverer names = new DefaultParameterNameDiscoverer();

    public String resolve(String expression, Method method, Object[] arguments, String tenantId) {
        if (tenantId == null || !tenantId.matches("[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException("A valid tenant is required for lock keys");
        }
        String[] parameters = names.getParameterNames(method);
        if (parameters == null) {
            throw new IllegalArgumentException("Lock key parameter names are unavailable");
        }
        Set<String> allowedVariables = Set.copyOf(Arrays.asList(parameters));
        var variables = VARIABLES.matcher(expression);
        while (variables.find()) {
            if (!allowedVariables.contains(variables.group(1))) {
                throw new IllegalArgumentException("Lock key references an unknown argument");
            }
        }
        var context = SimpleEvaluationContext.forReadOnlyDataBinding().build();
        for (int index = 0; index < parameters.length; index++) {
            context.setVariable(parameters[index], arguments[index]);
        }
        String part;
        try {
            part = parser.parseExpression(expression).getValue(context, String.class);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Lock key expression is invalid", exception);
        }
        if (part == null || !part.matches("[A-Za-z0-9:_-]{1,120}")) {
            throw new IllegalArgumentException("Lock key must use safe nonempty characters");
        }
        return "lock:v1:" + tenantId + ":" + part;
    }
}
