package com.archipelago.pagination.example.shell;

import com.archipelago.pagination.example.domain.Size;
import lombok.Data;

import java.time.LocalDate;

@Data
public class ShellRow {
    String beach;
    String species;
    String color;
    Size size;
    LocalDate discoveredOn;
}
