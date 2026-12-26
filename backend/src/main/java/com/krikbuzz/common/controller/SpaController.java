package com.krikbuzz.common.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Forwards client-side routes to the SPA entry point when static assets are bundled. */
@Controller
public class SpaController {

    @GetMapping({"/login", "/signup", "/matches", "/matches/{id:[a-zA-Z0-9_-]+}"})
    public String forwardSpa() {
        return "forward:/index.html";
    }
}
