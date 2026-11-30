package com.tradingapp.accounts.context;

import com.tradingapp.accounts.api.ApiException;
import com.tradingapp.accounts.api.ErrorCode;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** Builds the {@link RequestContext} for controller methods that take one. */
public class RequestContextResolver implements HandlerMethodArgumentResolver {

    public static final String USER_HEADER = "X-User-Id";
    public static final String INTERACTION_HEADER = "X-Interaction-Type";
    public static final String REQUEST_ID_HEADER = "X-Request-Id";

    private static final Pattern ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == RequestContext.class;
    }

    @Override
    public RequestContext resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer mavContainer,
            NativeWebRequest request,
            WebDataBinderFactory binderFactory) {
        String userId = request.getHeader(USER_HEADER);
        if (userId == null || !ID.matcher(userId).matches()) {
            throw new ApiException(ErrorCode.UNAUTHENTICATED, "Missing or invalid " + USER_HEADER + " header.");
        }
        String requestId = request.getHeader(REQUEST_ID_HEADER);
        if (requestId == null || !ID.matcher(requestId).matches())
            requestId = UUID.randomUUID().toString();
        return new RequestContext(userId, interaction(request.getHeader(INTERACTION_HEADER)), requestId);
    }

    private static InteractionType interaction(String header) {
        if (header == null) return InteractionType.USER;
        return switch (header.toLowerCase(Locale.ROOT)) {
            case "user" -> InteractionType.USER;
            case "batch" -> InteractionType.BATCH;
            default ->
                throw new ApiException(ErrorCode.INVALID_REQUEST, INTERACTION_HEADER + " must be 'user' or 'batch'.");
        };
    }
}
