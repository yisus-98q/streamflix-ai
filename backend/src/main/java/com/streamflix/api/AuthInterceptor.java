package com.streamflix.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;

/**
 * Toda la API exige sesion, salvo el login. El ADMIN accede a todo; un USUARIO solo a sus propios datos
 * ({userId} o {id} en /api/users/{id}/..., ?userId=suId) y nunca a los endpoints marcados con @AdminOnly.
 * Los endpoints con userId en el cuerpo (asistente, encuesta) lo validan con AuthService.requireOwn.
 */
@Configuration
public class AuthInterceptor implements HandlerInterceptor, WebMvcConfigurer {
    private final AuthService auth;

    public AuthInterceptor(AuthService auth) { this.auth = auth; }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**").excludePathPatterns("/api/auth/login", "/api/auth/register",
                "/api/auth/showcase", "/api/genres", "/api/media/**"); // genres: taxonomia publica (registro); /api/media valida su propia firma temporal (MediaLibrary)
    }

    static String bearer(String h) { return h != null && h.startsWith("Bearer ") ? h.substring(7) : null; }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) throws Exception {
        if ("OPTIONS".equals(req.getMethod())) return true;
        AuthService.Session s = auth.session(bearer(req.getHeader("Authorization")));
        if (s == null) return deny(res, 401, "Inicia sesión para continuar");
        req.setAttribute(AuthService.ATTR, s);
        if (s.admin()) return true;

        // Se decide sobre el metodo y las variables que Spring ya resolvio, no sobre el texto crudo de la URI:
        // "/api/users;x" o "/api/%75sers" llegan al mismo metodo que "/api/users" y antes saltaban la comprobacion.
        if (!(handler instanceof HandlerMethod hm)) return true; // sin controlador: Spring responde 404
        if (hm.hasMethodAnnotation(AdminOnly.class) || hm.getBeanType().isAnnotationPresent(AdminOnly.class))
            return deny(res, 403, "Esta sección es solo para el administrador");
        String pattern = String.valueOf(req.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
        @SuppressWarnings("unchecked")
        Map<String, String> vars = (Map<String, String>) req.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        String other = vars == null ? null : vars.get("userId");
        if (other == null && vars != null && pattern.startsWith("/api/users/{id}")) other = vars.get("id");
        if (other == null) other = req.getParameter("userId");
        if (other != null && !other.trim().equals(String.valueOf(s.userId())))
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
