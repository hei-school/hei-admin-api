package school.hei.haapi.endpoint.rest.mapper;

import static school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome.ERROR;
import static school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome.FAILED_IN_PSP;
import static school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome.REFERENCE_NOT_FOUND_IN_PSP;
import static school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome.STILL_VERIFYING;
import static school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome.VERIFIED;

import java.util.List;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Component;
import school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryItem;
import school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome;
import school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryResult;
import school.hei.haapi.model.dto.MpbsVerificationRetryDto;

@Component
@AllArgsConstructor
public class MpbsVerificationRetryMapper {
  private final UserMapper userMapper;

  public MpbsVerificationRetryResult toRest(List<MpbsVerificationRetryDto> retries) {
    return new MpbsVerificationRetryResult()
        .retried(retries.size())
        .verified(countOf(retries, VERIFIED))
        .stillVerifying(countOf(retries, STILL_VERIFYING))
        .failedInPsp(countOf(retries, FAILED_IN_PSP))
        .referenceNotFoundInPsp(countOf(retries, REFERENCE_NOT_FOUND_IN_PSP))
        .errored(countOf(retries, ERROR))
        .items(retries.stream().map(this::toRest).toList());
  }

  public MpbsVerificationRetryItem toRest(MpbsVerificationRetryDto retry) {
    var mpbs = retry.mpbs();
    return new MpbsVerificationRetryItem()
        .mpbsId(mpbs.getId())
        .pspId(mpbs.getPspId())
        .feeId(mpbs.getFee().getId())
        .student(userMapper.toIdentifier(mpbs.getStudent()))
        .previousStatus(retry.previousStatus())
        .newStatus(retry.newStatus())
        .feeStatus(mpbs.getFee().getStatus())
        .outcome(retry.outcome())
        .message(retry.message());
  }

  private int countOf(
      List<MpbsVerificationRetryDto> retries, MpbsVerificationRetryOutcome outcome) {
    return (int) retries.stream().filter(retry -> outcome.equals(retry.outcome())).count();
  }
}
