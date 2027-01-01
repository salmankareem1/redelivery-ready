package io.github.salmankareem1.redelivery.analytics;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Works out the cost of a delay from the user's own figures. Nothing is stored. */
@RestController
public class DelayCostController {

    @PostMapping("/api/delay-cost")
    public DelayCost calculate(@RequestBody DelayCost.Request request) {
        try {
            return DelayCost.of(request);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);
        }
    }
}
