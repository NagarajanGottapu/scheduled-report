package com.growfin.scheduledreport.dto;

import java.time.Instant;

public record NextRunOccurrenceDto(
        Instant utc,
        String local,
        String timezone
) {}
