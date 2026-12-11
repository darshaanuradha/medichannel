package com.medichannel.backend.security;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Extracts a bounded, sanitized numeric client {@link InetAddress} from the active servlet
 * request for FR-021 audit logging (PostgreSQL INET column). Returns {@code null} when invoked
 * outside an HTTP request or if the value is not a literal IPv4/IPv6 address.
 */
public final class ClientIpResolver {

    private static final int MAX_IP_LENGTH = 45;

    private ClientIpResolver() {
    }

    public static InetAddress resolveCurrentRequestIp() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            return resolve(servletAttributes.getRequest());
        }
        return null;
    }

    public static InetAddress resolve(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String firstHop = forwarded.split(",", 2)[0].trim();
            InetAddress parsed = parseLiteralIp(firstHop);
            if (parsed != null) {
                return parsed;
            }
        }
        return parseLiteralIp(request.getRemoteAddr());
    }

    public static InetAddress parseLiteralIp(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_IP_LENGTH) {
            return null;
        }
        boolean hasSeparator = false;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            boolean valid = (c >= '0' && c <= '9')
                    || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F')
                    || c == '.'
                    || c == ':';
            if (!valid) {
                return null;
            }
            if (c == '.' || c == ':') {
                hasSeparator = true;
            }
        }
        if (!hasSeparator) {
            return null;
        }
        try {
            return InetAddress.getByName(trimmed);
        } catch (UnknownHostException exception) {
            return null;
        }
    }
}
