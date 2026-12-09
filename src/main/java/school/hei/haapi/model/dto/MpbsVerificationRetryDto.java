package school.hei.haapi.model.dto;

import school.hei.haapi.endpoint.rest.model.MpbsStatus;
import school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome;
import school.hei.haapi.model.mpbs.Mpbs;

public record MpbsVerificationRetryDto(
    Mpbs mpbs,
    MpbsStatus previousStatus,
    MpbsStatus newStatus,
    MpbsVerificationRetryOutcome outcome,
    String message) {}
