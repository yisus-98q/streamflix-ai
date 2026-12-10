package com.streamflix.api;

import java.lang.annotation.*;

/** Endpoint (o controlador entero) reservado al rol ADMIN. Lo aplica AuthInterceptor sobre el metodo ya resuelto. */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AdminOnly {}
