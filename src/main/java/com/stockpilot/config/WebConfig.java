package com.stockpilot.config;

import jakarta.servlet.MultipartConfigElement;
import org.springframework.boot.web.servlet.MultipartConfigFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.config.annotation.ContentNegotiationConfigurer;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Paths;

/**
 * Uploaded product photos live in the "uploads" folder next to where the
 * app is started from, and are served back at /uploads/...
 * Example: uploads/products/product-5-abc.jpg -> /uploads/products/product-5-abc.jpg
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    /** Folder (relative to the project working directory) for uploaded photos. */
    public static final String UPLOAD_DIR = "uploads/products";

    /** Folder for uploaded profile photos (Owner/Staff avatar). */
    public static final String PROFILE_UPLOAD_DIR = "uploads/profiles";

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        java.nio.file.Path uploads = Paths.get("uploads").toAbsolutePath();
        try {
            java.nio.file.Files.createDirectories(uploads.resolve("products"));
            java.nio.file.Files.createDirectories(uploads.resolve("profiles"));
        } catch (java.io.IOException ignored) { /* folder is created again on upload */ }
        String location = uploads.toUri().toString();
        if (!location.endsWith("/")) location += "/";
        registry.addResourceHandler("/uploads/**").addResourceLocations(location);
    }

    /** Serve the PWA manifest with its proper type so phones offer Install. */
    @Override
    public void configureContentNegotiation(ContentNegotiationConfigurer configurer) {
        configurer.mediaType("webmanifest", MediaType.parseMediaType("application/manifest+json"));
    }

    /** Allow photo uploads up to 5 MB (Spring's default limit is only 1 MB). */
    @Bean
    public MultipartConfigElement multipartConfigElement() {
        MultipartConfigFactory factory = new MultipartConfigFactory();
        factory.setMaxFileSize(DataSize.ofMegabytes(5));
        factory.setMaxRequestSize(DataSize.ofMegabytes(6));
        return factory.createMultipartConfig();
    }
}
