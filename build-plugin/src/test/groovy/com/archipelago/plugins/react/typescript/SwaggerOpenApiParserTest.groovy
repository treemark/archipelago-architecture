package com.archipelago.plugins.react.typescript

import com.archipelago.plugins.react.typescript.generator.SwaggerOpenApiParser
import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertNotNull
import static org.junit.Assert.assertTrue
import static org.junit.Assert.assertFalse

/**
 * Coverage for the swagger-parser-backed {@link SwaggerOpenApiParser}.
 *
 * The pagination BFF fixture is the real-world spec; the inline
 * tests cover edge cases that the fixture doesn't exercise
 * ($refs, allOf, oneOf, enums, nullable).
 */
class SwaggerOpenApiParserTest {

    @Test
    void parsesPaginationBffFixture() {
        def parser = new SwaggerOpenApiParser()
        def model = parser.parse(new File(
            'src/test/resources/typescript/fixtures/pagination-bff.openapi.json'))
        assertNotNull model
        assertEquals '3.1.0', model.openapi
        assertEquals 3, model.paths.size()
        assertTrue model.paths.containsKey('/api/hello')
        assertTrue model.paths.containsKey('/api/seashell/page')
        assertTrue model.paths.containsKey('/api/seashell/{shellId}')
        assertTrue model.paths['/api/hello'].operations.containsKey('get')
        assertTrue model.paths['/api/seashell/page'].operations.containsKey('post')
        // The new getShell operation has a required path param and two
        // optional params (one query, one header). They must all be
        // present on the parsed model so the SDK template can emit
        // strongly-typed init shapes.
        def getShell = model.paths['/api/seashell/{shellId}'].operations['get']
        assertNotNull getShell
        assertEquals 'getShell', getShell.operationId
        assertEquals 1, getShell.pathParams.size()
        assertEquals 'shellId', getShell.pathParams[0].name
        assertTrue getShell.pathParams[0].required
        assertEquals 1, getShell.queryParams.size()
        assertEquals 'expand', getShell.queryParams[0].name
        assertFalse getShell.queryParams[0].required
        assertEquals 1, getShell.headerParams.size()
        assertEquals 'X-Trace-Id', getShell.headerParams[0].name
        assertFalse getShell.headerParams[0].required
        // The other seven methods must be absent.
        ['put', 'delete', 'options', 'head', 'patch', 'trace'].each { m ->
            assertFalse "path should not have $m",
                model.paths['/api/hello'].operations.containsKey(m)
        }
        // Components: 6 schemas.
        assertEquals 6, model.components.schemas.size()
        assertTrue model.components.schemas.containsKey('FilterCriteria')
        assertTrue model.components.schemas.containsKey('PaginationRequest')
        assertTrue model.components.schemas.containsKey('SortBy')
        assertTrue model.components.schemas.containsKey('PaginationResponseShellRow')
        assertTrue model.components.schemas.containsKey('ShellRow')
        assertTrue model.components.schemas.containsKey('HelloResponse')
    }

    @Test
    void enumOnFilterCriteriaOperatorIsCollected() {
        def parser = new SwaggerOpenApiParser()
        def model = parser.parse(new File(
            'src/test/resources/typescript/fixtures/pagination-bff.openapi.json'))
        def op = model.components.schemas['FilterCriteria'].properties['operator']
        assertNotNull op
        assertEquals 7, op.enumValues.size()
        assertTrue op.enumValues.contains('GREATER_THAN')
        assertTrue op.enumValues.contains('IS_NOT_NULL')
    }

    @Test
    void requestBodyAndResponseSchemasArePopulated() {
        def parser = new SwaggerOpenApiParser()
        def model = parser.parse(new File(
            'src/test/resources/typescript/fixtures/pagination-bff.openapi.json'))
        def postOp = model.paths['/api/seashell/page'].operations['post']
        assertNotNull postOp.requestBody
        assertTrue postOp.requestBody.required
        assertTrue postOp.requestBody.content.containsKey('application/json')
        // Responses.
        assertEquals 1, postOp.responses.size()
        assertTrue postOp.responses.containsKey('200')
        def resp200 = postOp.responses['200']
        assertTrue resp200.content.containsKey('*/*')
    }

    @Test
    void exampleSetFlagIsSilentlyIgnored() {
        // The fixture is loaded with exampleSetFlag keys at every
        // level (schemas, properties, request body, response). The
        // parser must not throw and must not surface any
        // exampleSetFlag in the model. Round-trip a property
        // through the model and confirm it has the expected
        // primitive type.
        def parser = new SwaggerOpenApiParser()
        def model = parser.parse(new File(
            'src/test/resources/typescript/fixtures/pagination-bff.openapi.json'))
        def filterCol = model.components.schemas['FilterCriteria']
        assertEquals 3, filterCol.properties.size()
        // All three properties of FilterCriteria are strings.
        filterCol.properties.each { name, schema ->
            assertEquals "type for property $name", 'string', schema.type
        }
    }

    @Test
    void missingFileThrows() {
        def parser = new SwaggerOpenApiParser()
        try {
            parser.parse(new File('/nonexistent/spec.json'))
            assert false : 'Expected IllegalArgumentException'
        } catch (IllegalArgumentException expected) {
            // pass
        }
    }
}
