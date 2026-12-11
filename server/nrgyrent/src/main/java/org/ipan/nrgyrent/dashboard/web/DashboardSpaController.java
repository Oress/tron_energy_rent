package org.ipan.nrgyrent.dashboard.web;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class DashboardSpaController {

    @GetMapping("/dashboard")
    public String redirectDashboardRoot() {
        return "redirect:/dashboard/";
    }

    @GetMapping({
            "/dashboard/",
            "/dashboard/{p1:[^\\.]+}",
            "/dashboard/{p1:[^\\.]+}/{p2:[^\\.]+}",
            "/dashboard/{p1:[^\\.]+}/{p2:[^\\.]+}/{p3:[^\\.]+}"
    })
    public String forwardDashboardSpa(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache, no-store, must-revalidate");
        return "forward:/dashboard/index.html";
    }
}
