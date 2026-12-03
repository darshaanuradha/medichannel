package com.medichannel.backend.config;

import com.medichannel.backend.service.RateLimitEnforcementService;
import com.medichannel.backend.service.RateLimitExceededException;
import com.medichannel.backend.service.RateLimitPurpose;
import com.medichannel.backend.service.RateLimitStoreUnavailableException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.HandlerInterceptor;

public class StaffActivationRateLimitInterceptor implements HandlerInterceptor {

    private final RateLimitEnforcementService rateLimitEnforcementService;

    public StaffActivationRateLimitInterceptor(
            RateLimitEnforcementService rateLimitEnforcementService) {
        this.rateLimitEnforcementService = Objects.requireNonNull(rateLimitEnforcementService);
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler) throws IOException {
        if (!"POST".equals(request.getMethod())) {
            return true;
        }
        try {
            rateLimitEnforcementService.check(
                    RateLimitPurpose.ACTIVATION_ATTEMPT,
                    sourceIpScope(request.getRemoteAddr()));
            return true;
        } catch (RateLimitExceededException exception) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader(HttpHeaders.RETRY_AFTER,
                    Long.toString(exception.retryAfterSeconds()));
            writeNoStoreError(response, "Too many activation attempts");
            return false;
        } catch (RateLimitStoreUnavailableException exception) {
            response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
            writeNoStoreError(response, "Activation is temporarily unavailable");
            return false;
        }
    }

    private static void writeNoStoreError(HttpServletResponse response, String message)
            throws IOException {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"error\":\"" + message + "\"}");
    }

    private static String sourceIpScope(String remoteAddress) {
        if (remoteAddress == null || remoteAddress.isBlank()) {
            throw new RateLimitStoreUnavailableException();
        }
        try {
            byte[] address;
            if (remoteAddress.indexOf(':') >= 0) {
                String addressWithoutZone = remoteAddress.split("%", 2)[0];
                if (!addressWithoutZone.matches("[0-9A-Fa-f:.]+")) {
                    throw new RateLimitStoreUnavailableException();
                }
                address = InetAddress.getByName(addressWithoutZone).getAddress();
                if (isIpv4MappedAddress(address)) {
                    address = Arrays.copyOfRange(address, 12, 16);
                }
            } else {
                String[] octets = remoteAddress.split("\\.", -1);
                if (octets.length != 4) {
                    throw new RateLimitStoreUnavailableException();
                }
                address = new byte[4];
                for (int index = 0; index < octets.length; index++) {
                    if (!octets[index].matches("[0-9]{1,3}")) {
                        throw new RateLimitStoreUnavailableException();
                    }
                    int value = Integer.parseInt(octets[index]);
                    if (value > 255) {
                        throw new RateLimitStoreUnavailableException();
                    }
                    address[index] = (byte) value;
                }
            }
            return "source-ip:" + HexFormat.of().formatHex(address);
        } catch (UnknownHostException | NumberFormatException exception) {
            throw new RateLimitStoreUnavailableException();
        }
    }

    private static boolean isIpv4MappedAddress(byte[] address) {
        if (address.length != 16 || address[10] != (byte) 0xff
                || address[11] != (byte) 0xff) {
            return false;
        }
        for (int index = 0; index < 10; index++) {
            if (address[index] != 0) {
                return false;
            }
        }
        return true;
    }
}
