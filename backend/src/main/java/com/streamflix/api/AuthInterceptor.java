package com.streamflix.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Toda la API exige sesion, salvo el login. El ADMIN accede a todo; un USUARIO solo a sus propios datos
 * (/api/users/{suId}/..., ?userId=suId) y nunca a evaluacion, arbol, estadisticas, lista de usuarios ni resumen de encuestas.
 * Los endpoints con userId en el cuerpo (asistente, encuesta) lo validan con AuthService.requireOwn.
 */
@Configuration
public class AuthInterceptor implements HandlerInterceptor, WebMvcConfigurer {
    private static final Pattern USER_PATH = Pattern.compile("^/api/users/(\\d+)");
    private final AuthService auth;

    public AuthInterceptor(AuthService auth) { this.auth = auth; }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**").excludePathPatterns("/api/auth/login", "/api/auth/showcase");
    }

    static String bearer(String h) { return h != null && h.startsWith("Bearer ") ? h.substring(7) : null; }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) throws Exception {
        if ("OPTIONS".equals(req.getMethod())) return true;
        AuthService.Session s = auth.session(bearer(req.getHeader("Authorization")));
        if (s == null) return deny(res, 401, "Inicia sesión para continuar");
        req.setAttribute(AuthService.ATTR, s);
        if (s.admin()) return true;

        String path = req.getRequestURI();
        boolean adminOnly = path.equals("/api/users") || path.startsWith("/api/evaluation") || path.equals("/api/decision-tree")
                || path.equals("/api/stats") || (path.equals("/api/survey") && "GET".equals(req.getMethod()));
        if (adminOnly) return deny(res, 403, "Esta sección es solo para el administrador");
        Matcher m = USER_PATH.matcher(path);
        String other = m.find() ? m.group(1) : req.getParameter("userId");
        if (other != null && !other.equals(String.valueOf(s.userId())))
            return deny(res, 403, "No puedes acceder a los datos de otro usuario");
        return true;
    }

    private static boolean deny(HttpServletResponse res, int status, String msg) throws Exception {
        res.setStatus(status);
        res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write("{\"error\":\"" + msg + "\"}"); // mensajes fijos, sin datos del cliente
        return false;
    }
}
