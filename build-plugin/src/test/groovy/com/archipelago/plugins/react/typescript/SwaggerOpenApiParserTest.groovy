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
        // Session 31: the form CRUD + meta + type-ahead +
        // validate endpoints (all on the same controller
        // `/api/seashell/form/...`) joined the closure when
        // session 30's record-attribute fix made the
        // record DTOs introspectable. The example now has
        // 7 paths in the spec; previously it had 3
        // (hello, page, getShell). The getShell path
        // (/api/seashell/{shellId}) was retired when the
        // form CRUD became the single read/edit surface.
        assertEquals 7, model.paths.size()
        assertTrue model.paths.containsKey('/api/hello')
        assertTrue model.paths.containsKey('/api/seashell/page')
        assertTrue model.paths.containsKey('/api/seashell/form')
        assertTrue model.paths.containsKey('/api/seashell/form/{id}')
        assertTrue model.paths.containsKey('/api/seashell/form/validate')
        assertTrue model.paths.containsKey('/api/seashell/form/meta')
        assertTrue model.paths.containsKey('/api/seashell/form/type-ahead')
        assertTrue model.paths['/api/hello'].operations.containsKey('get')
        assertTrue model.paths['/api/seashell/page'].operations.containsKey('post')
        // The form CRUD path: getSeashellFormById has a
        // required path param. (This is the new home of the
        // "get-by-id" test that used to be on getShell; the
        // getShell operation was retired when the form
        // controller became the single read surface.)
        def getById = model.paths['/api/seashell/form/{id}'].operations['get']
        assertNotNull getById
        assertEquals 'getSeashellFormById', getById.operationId
        assertEquals 1, getById.pathParams.size()
        assertEquals 'id', getById.pathParams[0].name
        assertTrue getById.pathParams[0].required
        // The other seven methods must be absent from /api/hello.
        ['put', 'delete', 'options', 'head', 'patch', 'trace'].each { m ->
            assertFalse "path should not have $m",
                model.paths['/api/hello'].operations.containsKey(m)
        }
        // Components: 13 schemas (was 6 pre-form-controller;
        // 7 added by the form controller's record DTOs:
        // ShellForm, BeachOption, TypeAheadResponseBeachOption,
        // Constraints, FormDefinitionShellForm,
        // FormFieldDefinition, ValueSource). The exact list
        // is a snapshot; the contract is that every model
        // the SDK can reference is present.
        assertEquals 13, model.components.schemas.size()
        assertTrue model.components.schemas.containsKey('FilterCriteria')
        assertTrue model.components.schemas.containsKey('PaginationRequest')
        assertTrue model.components.schemas.containsKey('SortBy')
        assertTrue model.components.schemas.containsKey('PaginationResponseShellRow')
        assertTrue model.components.schemas.containsKey('ShellRow')
        assertTrue model.components.schemas.containsKey('HelloResponse')
        assertTrue model.components.schemas.containsKey('ShellForm')
        assertTrue model.components.schemas.containsKey('BeachOption')
        assertTrue model.components.schemas.containsKey('TypeAheadResponseBeachOption')
        assertTrue model.components.schemas.containsKey('Constraints')
        assertTrue model.components.schemas.containsKey('FormDefinitionShellForm')
        assertTrue model.components.schemas.containsKey('FormFieldDefinition')
        assertTrue model.components.schemas.containsKey('ValueSource')
    }

    @Test
    void enumOnFilterCriteriaOperatorIsCollected() {
        def parser = new SwaggerOpenApiParser()
        def model = parser.parse(new File(
            'src/test/resources/typescript/fixtures/pagination-bff.openapi.json'))
        def op = model.components.schemas['FilterCriteria'].properties['operator']
        assertNotNull op
        // Session 31: the operator enum expanded in a prior
        // session (sessions 22-28 grew it from the original
        // 7-value set to the current 13). The old golden
        // fixture was frozen at 7, which kept this test
        // passing-by-accident for fixtures on disk; the new
        // fixture exposes the real count. The test still
        // asserts the two original values are present.
        assertEquals 13, op.enumValues.size()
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
