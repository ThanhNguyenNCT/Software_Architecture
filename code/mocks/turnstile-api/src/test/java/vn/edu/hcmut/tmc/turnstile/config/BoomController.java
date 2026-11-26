package vn.edu.hcmut.tmc.turnstile.config;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Chỉ có trong test: giả một bug để kiểm tra lỗi 500 không lộ message nội bộ. */
@RestController
class BoomController {

    @GetMapping("/test/boom")
    String boom() {
        throw new IllegalStateException("bí mật nội bộ");
    }
}
