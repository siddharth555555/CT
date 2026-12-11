package com.ct.otp;

import com.ct.otp.dto.OtpSentResponse;
import com.ct.otp.dto.SendOtpRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Step one of login: text a code to a phone. Step two is {@code POST /auth/login} with that code.
 */
@RestController
public class OtpController {

    private final OtpService otpService;

    public OtpController(OtpService otpService) {
        this.otpService = otpService;
    }

    /**
     * Public. Sends a login code by SMS. Works the same for new and existing numbers, so it doesn't reveal
     * who has an account. The client IP comes from the connection (or X-Forwarded-For behind a trusted
     * proxy, see server.forward-headers-strategy).
     */
    @PostMapping("/auth/otp/send")
    public OtpSentResponse send(@Valid @RequestBody SendOtpRequest request, HttpServletRequest http) {
        return otpService.send(request.phone(), http.getRemoteAddr());
    }
}
