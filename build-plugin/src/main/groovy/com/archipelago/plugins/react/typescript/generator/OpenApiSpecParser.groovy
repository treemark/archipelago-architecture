package com.archipelago.plugins.react.typescript.generator

/**
 * Strategy for reading an OpenAPI 3.x document into the in-memory
 * {@link OpenApiModel}. The default implementation is
 * {@link SwaggerOpenApiParser}, but tests can substitute a hand-rolled
 * one to keep the generator tests fast and free of the swagger-parser
 * dependency.
 */
interface OpenApiSpecParser {
    /**
     * Read the spec at the given path and return a populated
     * {@link OpenApiModel}.
     *
     * @throws IllegalArgumentException if the file cannot be parsed.
     */
    OpenApiModel parse(File specFile)
}
