package com.archipelago.plugins.react.typescript

import com.archipelago.plugins.react.typescript.generator.OpenApiModel
import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertNotNull
import static org.junit.Assert.assertTrue

/** Smoke tests for the in-memory model. */
class OpenApiModelTest {

    @Test
    void emptyModelIsValid() {
        def m = new OpenApiModel()
        assertNotNull m.paths
        assertNotNull m.components.schemas
        assertEquals 0, m.paths.size()
    }

    @Test
    void pathItemPreservesOperationOrder() {
        def m = new OpenApiModel()
        def path = new OpenApiModel.PathItem()
        path.operations['get'] = op('get')
        path.operations['post'] = op('post')
        path.operations['delete'] = op('delete')
        m.paths['/x'] = path
        def keys = m.paths['/x'].operations.keySet().toList()
        // LinkedHashMap preserves insertion order.
        assertEquals(['get', 'post', 'delete'], keys)
    }

    @Test
    void parameterCarriesLocation() {
        def p = new OpenApiModel.Parameter(name: 'id', in: 'path',
            required: true)
        def s = new OpenApiModel.Schema(type: 'string')
        p.schema = s
        assertEquals 'path', p.in
        assertEquals s, p.schema
    }

    @Test
    void schemaIsNullable() {
        def s = new OpenApiModel.Schema(type: 'string', nullable: true)
        assertTrue s.nullable
    }

    @Test
    void schemaRefNameIsCaptured() {
        def s = new OpenApiModel.Schema(refName: 'ShellRow')
        assertEquals 'ShellRow', s.refName
    }

    private static OpenApiModel.Operation op(String id) {
        def o = new OpenApiModel.Operation()
        o.operationId = id
        return o
    }
}
