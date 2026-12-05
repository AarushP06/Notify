package com.notify.infrastructure;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class SpaFallbackController {

    // Client routes are served by React. API, assets, and file requests retain their own handling.
    @GetMapping({"/{path:^(?!api$|assets$)[^.]+$}", "/{path:^(?!api$|assets$)[^.]+$}/**"})
    public String forwardToIndex() {
        return "forward:/index.html";
    }
}
