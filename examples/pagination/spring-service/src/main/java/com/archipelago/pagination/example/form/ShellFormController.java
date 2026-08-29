package com.archipelago.pagination.example.form;

import com.archipelago.core.form.model.FormDefinition;
import com.archipelago.core.form.model.TypeAheadResponse;
import com.archipelago.core.form.web.FormIntent;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * BFF controller for the {@code seashell} form. Exposes
 * the framework's six form endpoints plus a seventh
 * type-ahead endpoint, all under {@code /api/seashell/form}
 * and the {@code SeaShellForm} OpenAPI tag. Sits next to
 * the paginated-table controller (at {@code /api/seashell}
 * on the {@code seashell} tag) without any path collision.
 *
 * <p>The form controller is on its own tag (generated as
 * {@code SeaShellFormService} in the per-tag SDK); the
 * pagination controller stays on the original lowercase
 * {@code seashell} tag ({@code SeashellService}). The two
 * SDK classes are independent — a UI panel that needs
 * both mounts two service instances.
 */
@RestController
@RequestMapping("/api/seashell/form")
@Tag(name = "SeaShellForm", description = "Sea shell form (CRUD + validation + metadata + type-ahead)")
public class ShellFormController {

    private final ShellFormService service;

    public ShellFormController(ShellFormService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Create a new sea shell from a form submission")
    public ResponseEntity<ShellForm> postSeashellForm(
            @RequestHeader(value = FormIntent.HEADER, required = false) FormIntent intent,
            @Valid @RequestBody ShellForm form) {
        // The intent header is parsed but not currently
        // branched on for the create path (no domain rules
        // exist; Jakarta validation runs via @Valid
        // regardless). The seam is here for future domain
        // rules that want to behave differently under
        // LIVE_VALIDATE.
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(form));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Read a sea shell for editing; returns the form with current id and version")
    public ShellForm getSeashellFormById(@PathVariable UUID id) {
        return service.load(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an existing sea shell; optimistic locking via the form's version field")
    public ShellForm putSeashellFormById(
            @PathVariable UUID id,
            @RequestHeader(value = FormIntent.HEADER, required = false) FormIntent intent,
            @Valid @RequestBody ShellForm form) {
        return service.update(id, form);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a sea shell; 204 on success, 404 on miss")
    public ResponseEntity<Void> deleteSeashellFormById(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/validate")
    @Operation(summary = "Dry-run validation: run domain rules without saving. 204 on success, 400 on rule violation.")
    public ResponseEntity<Void> postSeashellFormValidate(
            @RequestHeader(value = FormIntent.HEADER, required = false) FormIntent intent,
            @Valid @RequestBody ShellForm form) {
        // @Valid runs Jakarta Bean Validation; the framework's
        // FormExceptionHandler maps MethodArgumentNotValidException
        // to a 400 + form_validation envelope. The intent
        // header is parsed but not currently branched on
        // (no domain rules exist; Jakarta validation runs
        // identically for both intents today). The seam
        // is here for future domain rules.
        service.validate(form);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/meta")
    @Operation(summary = "Per-resource form metadata: field types, constraints, type-ahead config, custom-type extensions")
    public FormDefinition<ShellForm> getSeashellFormMeta() {
        return ShellFormMetadata.DEFINITION;
    }

    @GetMapping("/type-ahead")
    @Operation(summary = "Type-ahead search across beaches; returns the top-N matches ordered by name")
    public TypeAheadResponse<BeachOption> getSeashellFormBeachTypeAhead(
            @RequestParam(value = "query", required = false) String query,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        // Cap the page size defensively; the React library
        // is configured for 10 but a hand-crafted client
        // shouldn't be able to ask for 10,000.
        int limit = Math.min(Math.max(pageSize, 1), 50);
        return service.listTypeAheadBeaches(query, limit);
    }
}