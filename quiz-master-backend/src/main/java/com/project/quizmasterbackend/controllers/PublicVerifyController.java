package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.VerifyView;
import com.project.quizmasterbackend.services.PublicRateLimiter;
import com.project.quizmasterbackend.services.VerifyService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public (no login) check that a result card or certificate is genuine. Rate limited per address; answers are never cached. */
@RestController
@RequestMapping("/api/public/verify")
public class PublicVerifyController {

    private final VerifyService verify;
    private final PublicRateLimiter limiter;

    public PublicVerifyController(VerifyService verify, PublicRateLimiter limiter) {
        this.verify = verify;
        this.limiter = limiter;
    }

    @GetMapping("/{code}")
    public ResponseEntity<VerifyView> verify(@PathVariable String code, HttpServletRequest request) {
        limiter.check(request.getRemoteAddr());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(verify.verify(code));
    }
}
