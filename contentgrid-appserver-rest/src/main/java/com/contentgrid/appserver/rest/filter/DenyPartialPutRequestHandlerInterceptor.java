package com.contentgrid.appserver.rest.filter;

import com.contentgrid.appserver.rest.exception.ForbiddenRequestHeaderException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.HandlerInterceptor;

public class DenyPartialPutRequestHandlerInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler
    ) throws Exception {
        if (request.getMethod().equalsIgnoreCase("PUT") && request.getHeader(HttpHeaders.CONTENT_RANGE) != null) {
            throw new ForbiddenRequestHeaderException(HttpHeaders.CONTENT_RANGE);
        }
        return true;
    }
}
