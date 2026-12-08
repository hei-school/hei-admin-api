package school.hei.haapi.model.dto;

import school.hei.haapi.endpoint.rest.model.MpbsStatus;
import school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome;
import school.hei.haapi.model.mpbs.Mpbs;

/**
 * What a manually re-triggered PSP verification gave for one mobile payment: the payment as it was
 * before the retry, and what the PSP answered about it.
 */
public record MpbsVerificationRetryDto(
    Mpbs mpbs,
    MpbsStatus previousStatus,
    MpbsStatus newStatus,
    MpbsVerificationRetryOutcome outcome,
    String message) {}
