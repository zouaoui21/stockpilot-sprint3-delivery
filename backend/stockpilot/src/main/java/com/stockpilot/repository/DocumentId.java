package com.stockpilot.repository;

/** Identifier and readable number of a newly created business document. */
public record DocumentId(long id, String number) {
}
