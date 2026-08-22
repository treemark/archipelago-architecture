package com.archipelago.plugins.react.typescript.generator

import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.Operation
import io.swagger.v3.oas.models.PathItem as SwaggerPathItem
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.parameters.Parameter
import io.swagger.v3.oas.models.parameters.RequestBody
import io.swagger.parser.OpenAPIParser

/**
 * Reads OpenAPI 3.x specs into the in-memory {@link OpenApiModel}.
 * Backed by swagger-parser; vendor extensions like Springdoc's
 * {@code exampleSetFlag} are silently ignored.
 */
class SwaggerOpenApiParser implements OpenApiSpecParser {

    /** Parse the spec at the given path. */
    OpenApiModel parse(File specFile) {
        if (specFile == null || !specFile.exists()) {
            throw new IllegalArgumentException(
                "OpenAPI spec file does not exist: ${specFile?.path}")
        }
        def parsed = new OpenAPIParser().readContents(specFile.text, null, null)
        if (parsed == null || parsed.openAPI == null) {
            throw new IllegalArgumentException(
                "swagger-parser could not parse spec: ${specFile.path}. " +
                "Messages: ${parsed?.messages}")
        }
        return toModel(parsed.openAPI)
    }

    private OpenApiModel toModel(OpenAPI openAPI) {
        def model = new OpenApiModel()
        model.openapi = openAPI.openapi
        if (openAPI.info != null) {
            model.info.title = openAPI.info.title
            model.info.version = openAPI.info.version
        }
        if (openAPI.paths != null) {
            openAPI.paths.each { pathStr, pathItem ->
                model.paths[pathStr] = toPathItem(pathItem)
            }
        }
        if (openAPI.components != null) {
            if (openAPI.components.schemas != null) {
                openAPI.components.schemas.each { name, schema ->
                    model.components.schemas[name] = toSchema(schema)
                }
            }
            if (openAPI.components.responses != null) {
                openAPI.components.responses.each { name, resp ->
                    model.components.responses[name] = toResponse(resp)
                }
            }
            if (openAPI.components.parameters != null) {
                openAPI.components.parameters.each { name, param ->
                    model.components.parameters[name] = toParameter(param)
                }
            }
            if (openAPI.components.requestBodies != null) {
                openAPI.components.requestBodies.each { name, body ->
                    model.components.requestBodies[name] = toRequestBody(body)
                }
            }
        }
        return model
    }

    private OpenApiModel.PathItem toPathItem(SwaggerPathItem pathItem) {
        def out = new OpenApiModel.PathItem()
        out.summary = pathItem.summary
        out.description = pathItem.description
        def entries = [
            ['get',     pathItem.get],
            ['put',     pathItem.put],
            ['post',    pathItem.post],
            ['delete',  pathItem.delete],
            ['options', pathItem.options],
            ['head',    pathItem.head],
            ['patch',   pathItem.patch],
            ['trace',   pathItem.trace],
        ]
        entries.each { entry ->
            if (entry[1] != null) {
                out.operations[entry[0]] = toOperation(entry[1])
            }
        }
        return out
    }

    private OpenApiModel.Operation toOperation(Operation op) {
        def out = new OpenApiModel.Operation()
        out.operationId = op.operationId
        out.summary = op.summary
        out.description = op.description
        out.tags = op.tags ?: []
        if (op.parameters != null) {
            op.parameters.each { p ->
                def mp = toParameter(p)
                switch (mp.in) {
                    case 'path':   out.pathParams   << mp; break
                    case 'query':  out.queryParams  << mp; break
                    case 'header': out.headerParams << mp; break
                    case 'cookie': out.cookieParams << mp; break
                }
            }
        }
        if (op.requestBody != null) {
            out.requestBody = toRequestBody(op.requestBody)
        }
        if (op.responses != null) {
            op.responses.each { statusCode, resp ->
                out.responses[statusCode.toString()] = toResponse(resp)
            }
        }
        return out
    }

    private OpenApiModel.Parameter toParameter(Parameter p) {
        def out = new OpenApiModel.Parameter()
        out.name = p.name
        out.in = p["in"]
        out.description = p.description
        out.required = p.required == true
        out.deprecated = p.deprecated == true
        if (p.schema != null) {
            out.schema = toSchema(p.schema)
        }
        return out
    }

    private OpenApiModel.RequestBody toRequestBody(RequestBody body) {
        def out = new OpenApiModel.RequestBody()
        out.description = body.description
        out.required = body.required == true
        if (body.content != null) {
            body.content.each { mediaType, media ->
                if (media?.schema != null) {
                    out.content[mediaType] = toSchema(media.schema)
                }
            }
        }
        return out
    }

    private OpenApiModel.Response toResponse(
            io.swagger.v3.oas.models.responses.ApiResponse resp) {
        def out = new OpenApiModel.Response()
        out.description = resp.description
        if (resp.content != null) {
            resp.content.each { mediaType, media ->
                if (media?.schema != null) {
                    out.content[mediaType] = toSchema(media.schema)
                }
            }
        }
        return out
    }

    private OpenApiModel.Schema toSchema(Schema schema) {
        def out = new OpenApiModel.Schema()
        // swagger-parser exposes $ref as a getter named `get$ref()`,
        // not a real field. Groovy's property syntax (`schema.$ref`)
        // doesn't reach it (the dot is treated as GString interp
        // start), and `schema.@ref` only works for actual fields.
        // Use reflection to call the getter directly.
        def refValue = getRefValue(schema)
        if (refValue != null) {
            def ref = refValue as String
            if (ref.startsWith('#/components/schemas/')) {
                out.refName = ref.substring('#/components/schemas/'.length())
            }
        }
        out.type = schema.type
        // OpenAPI 3.1 lets `type` be an array (e.g. ["string","null"]).
        // swagger-parser 2.1.x stores the array on `types` (a Set).
        // Collapse to the first non-null type + set nullable=true
        // if "null" is in the set. This handles both 3.0 (single
        // type) and 3.1 (typed union) uniformly.
        if (out.type == null && schema.types != null && !schema.types.isEmpty()) {
            def nonNull = schema.types.find { it != 'null' }
            if (nonNull != null) {
                out.type = nonNull
            }
            if (schema.types.contains('null')) {
                out.nullable = true
            }
        }
        out.format = schema.format
        out.description = schema.description
        if (schema.nullable == true && !out.nullable) {
            out.nullable = true
        }
        if (schema.properties != null) {
            schema.properties.each { name, propSchema ->
                out.properties[name] = toSchema(propSchema)
            }
        }
        out.required = schema.required ?: []
        if (schema.additionalProperties instanceof Schema) {
            out.additionalProperties = toSchema((Schema) schema.additionalProperties)
        }
        if (schema.items instanceof Schema) {
            out.items = toSchema((Schema) schema.items)
        }
        if (schema.oneOf != null) {
            out.oneOf = schema.oneOf.collect { toSchema(it) }
        }
        if (schema.anyOf != null) {
            out.anyOf = schema.anyOf.collect { toSchema(it) }
        }
        if (schema.allOf != null) {
            out.allOf = schema.allOf.collect { toSchema(it) }
        }
        // Same reflection dance for $enum — swagger-parser exposes
        // it as `getEnum()` (a method named getEnum, not a field
        // named $enum). Resolve to the field if present.
        def enumValue = getEnumValue(schema)
        if (enumValue != null) {
            out.enumValues = enumValue.collect { it?.toString() }
        }
        return out
    }

    /**
     * Reach into a swagger-parser {@link Schema} to read its
     * {@code $ref} property. The field is exposed via a
     * {@code get$ref()} getter; Groovy's property syntax can't
     * reach it because the {@code $} is a GString trigger.
     */
    private static Object getRefValue(Schema schema) {
        try {
            def m = Schema.class.getMethod('get$ref')
            return m.invoke(schema)
        } catch (NoSuchMethodException ignored) {
            return null
        }
    }

    /**
     * Reach into a swagger-parser {@link Schema} to read its
     * {@code enum} property. Note the field is named {@code _enum}
     * in some swagger-parser versions and {@code $enum} in
     * others; we try both, plus the {@code getEnum()} getter.
     */
    private static List<?> getEnumValue(Schema schema) {
        // Try getEnum() first.
        try {
            def m = Schema.class.getMethod('getEnum')
            def v = m.invoke(schema)
            if (v instanceof List) return v
        } catch (NoSuchMethodException ignored) {
            // fall through
        }
        // Try $enum field.
        try {
            def f = Schema.class.getDeclaredField('\$enum')
            f.setAccessible(true)
            def v = f.get(schema)
            if (v instanceof List) return v
        } catch (NoSuchFieldException ignored) {
            // fall through
        }
        return null
    }
}
