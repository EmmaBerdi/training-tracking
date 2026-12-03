package com.training.tracking.dto;

import java.util.List;

/** What picking a library entry hands the plan: setup photos the caller owns, in order. */
public record LibraryPickDto(List<String> imageIds) {
}
