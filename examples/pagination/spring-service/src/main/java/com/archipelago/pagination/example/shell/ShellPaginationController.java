package com.archipelago.pagination.example.shell;

import com.archipelago.core.pagination.model.PaginationRequest;
import com.archipelago.core.pagination.model.PaginationResponse;
import com.archipelago.pagination.example.domain.SeaShellRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/seashell")
public class ShellPaginationController {

    @Autowired
    SeaShellRepository seaShellRepository;

    @GetMapping
    public PaginationResponse<ShellRow> getPage(PaginationRequest request) {
        return null;
    }
}
