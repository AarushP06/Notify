package com.notify.infrastructure;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Pages handled by the React app; Spring serves index.html and React shows the page. */
@Controller
public class SpaRoutesController {

    @GetMapping("/register")
    public String forwardToIndex() {
        return "forward:/index.html";
    }
}
