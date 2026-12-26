package com.darcode.day04.web;

import com.darcode.day04.web.dto.PingResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * An endpoint that depends on nobody. It exists to measure the blast radius: if it slows down
 * while the carrier is slow, the damage has spread beyond the code that calls the carrier.
 */
@RestController
@RequestMapping("/api/v1")
public class PingController {

    @GetMapping("/ping")
    public PingResponse ping() {
        return new PingResponse("ok");
    }
}