package com.krikbuzz.common;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class SpaController {

    @GetMapping({"/login", "/signup", "/matches", "/matches/{id:[a-zA-Z0-9_-]+}"})
    public String forwardSpa() {
        return "forward:/index.html";
    }
}
