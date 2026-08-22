package com.archipelago.plugins.react.typescript.generator

/**
 * In-memory model of an OpenAPI 3.x document, normalised into a shape that
 * the Velocity template can render without knowing anything about
 * swagger-parser or io.swagger.v3.oas.models. The parser (see
 * {@link SwaggerOpenApiParser}) populates this model; the generator hands
 * it to Velocity.
 *
 * The model captures only what the {@code openapi-typescript} v7 output
 * needs:
 *
 *   - {@code paths} keyed by URL path string, with each entry holding
 *     the eight HTTP method slots (get, put, post, delete, options,
 *     head, patch, trace).
 *   - Each operation carries parameters (path / query / header / cookie),
 *     a requestBody (if any), and a responses map (keyed by status
 *     code as a string).
 *   - {@code components.schemas} as a flat name-to-Schema map, plus
 *     response / parameter / requestBody components for completeness.
 *   - Each {@link Schema} may be a reference (resolvable name only — the
 *     $ref body is the referenced Schema in the model), a primitive, an
 *     array, an object with {@code properties}, or a {@code oneOf} /
 *     {@code anyOf} / {@code allOf} composition.
 *
 * Anything the template does not need (descriptions, examples, vendor
 * extensions like Springdoc's {@code exampleSetFlag}, server URLs) is
 * dropped at parse time. This is intentional: the generator emits the
 * minimum type surface that {@code openapi-fetch} and
 * {@code openapi-react-query} actually consume.
 */
class OpenApiModel {

    String openapi
    Map<String, PathItem> paths = new LinkedHashMap<>()
    Components components = new Components()
    List<String> webhooks = []
    Map<String, Object> info = [:]

    static class PathItem {
        String summary
        String description
        Map<String, Operation> operations = new LinkedHashMap<>()
        // Each HTTP method maps to an Operation. Methods not present in
        // the spec are absent from the map (the template emits
        // `get?: never;` etc. for missing methods).
    }

    static class Operation {
        String operationId
        String summary
        String description
        List<String> tags = []
        // Parameters grouped by location for the template. The template
        // emits one entry per non-empty group; empty groups get the
        // standard `query?: never;` etc. shape that openapi-fetch relies
        // on.
        List<Parameter> pathParams = []
        List<Parameter> queryParams = []
        List<Parameter> headerParams = []
        List<Parameter> cookieParams = []
        // Request body: one of (a) a single media-type-keyed map of
        // schemas, (b) a single $ref to a request body component, or
        // (c) absent. The template emits a `body?: never;` placeholder
        // when this is null.
        RequestBody requestBody
        // Responses: keyed by status code string ("200", "4xx", "default").
        // Each entry has a schema (possibly null) and a description.
        Map<String, Response> responses = new LinkedHashMap<>()

        /**
         * The grouping key for the per-tag class-per-tag SDK
         * layout (see {@code dev-log/pagination-class-per-tag-sdk.md}).
         * Returns {@code tags[0]} when the operation has at
         * least one tag, otherwise the string {@code "default"}
         * so the operation falls into a fail-loud
         * {@code DefaultService} instead of being silently
         * dropped.
         */
        String getFirstTag() {
            return tags && !tags.isEmpty() ? tags[0] : 'default'
        }
    }

    static class Parameter {
        String name
        String in // "path" | "query" | "header" | "cookie"
        String description
        Boolean required = false
        Boolean deprecated = false
        Schema schema
    }

    static class RequestBody {
        String description
        Boolean required = false
        // Media-type -> Schema. The template picks the first entry's
        // schema for `application/json` if present, else `*/*` if
        // present, else the first entry.
        Map<String, Schema> content = new LinkedHashMap<>()
    }

    static class Response {
        String description
        Map<String, Schema> content = new LinkedHashMap<>()
    }

    static class Components {
        Map<String, Schema> schemas = new LinkedHashMap<>()
        Map<String, Response> responses = new LinkedHashMap<>()
        Map<String, Parameter> parameters = new LinkedHashMap<>()
        Map<String, RequestBody> requestBodies = new LinkedHashMap<>()
    }

    /**
     * A schema is one of: a reference (name set, no inline), a primitive
     * (type set), an array (items set), an object (properties or
     * additionalProperties set), or a composition (oneOf / anyOf / allOf
     * set). The template renders whichever combination of these fields is
     * populated. {@code nullable} is mapped to a union with {@code null}
     * at template time.
     */
    static class Schema {
        // Reference: when set, the schema is `$ref: '#/components/schemas/<name>'`.
        // The parser resolves refs into the components map; the template
        // uses the name to emit `components["schemas"]["Name"]` style
        // references where needed. For inline schemas (the more common
        // case after ref resolution), refName is null.
        String refName
        // Primitive / structural
        String type // "string" | "integer" | "number" | "boolean" | "object" | "array" | "null"
        String format // "int32" | "int64" | "float" | "double" | "date" | "date-time" | ...
        String description
        // Object shape
        Map<String, Schema> properties = new LinkedHashMap<>()
        List<String> required = []
        Schema additionalProperties
        // Array shape
        Schema items
        // Composition
        List<Schema> oneOf = []
        List<Schema> anyOf = []
        List<Schema> allOf = []
        // Enum (applies to string and integer types)
        List<String> enumValues = []
        // Nullability — OpenAPI 3.1 uses `type: ["string","null"]`; we
        // collapse to a `nullable: true` flag at parse time so the
        // template can handle both 3.0 and 3.1 uniformly.
        Boolean nullable = false
    }
}
