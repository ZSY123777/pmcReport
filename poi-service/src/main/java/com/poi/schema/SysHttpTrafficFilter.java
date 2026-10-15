package com.poi.schema;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * 记录每个 HTTP 请求的耗时与状态码（供运行态势 RPS / P95）。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class SysHttpTrafficFilter extends OncePerRequestFilter {

    public static final String ATTR_PATH = "sysMonitor.requestPath";

    private final SysHttpTrafficMonitor monitor;

    public SysHttpTrafficFilter(SysHttpTrafficMonitor monitor) {
        this.monitor = monitor;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        long t0 = System.nanoTime();
        String path = request.getRequestURI();
        request.setAttribute(ATTR_PATH, path);
        try {
            filterChain.doFilter(request, response);
        } finally {
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            monitor.record(path, response.getStatus(), ms);
        }
    }
}
