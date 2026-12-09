package school.hei.haapi.endpoint.rest.controller;

import static org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import lombok.AllArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import school.hei.haapi.endpoint.event.EventProducer;
import school.hei.haapi.endpoint.event.model.VerifyMpbsByXlsEvent;
import school.hei.haapi.endpoint.rest.mapper.MpbsMapper;
import school.hei.haapi.endpoint.rest.mapper.MpbsVerificationRetryMapper;
import school.hei.haapi.endpoint.rest.model.CrupdateMpbs;
import school.hei.haapi.endpoint.rest.model.Mpbs;
import school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryResult;
import school.hei.haapi.endpoint.rest.model.RetryMpbsVerification;
import school.hei.haapi.endpoint.rest.validator.CreateMpbsValidator;
import school.hei.haapi.service.MpbsService;
import school.hei.haapi.service.MpbsVerificationRetryService;
import school.hei.haapi.service.MpbsVerificationService;

@RestController
@AllArgsConstructor
public class MpbsController {
  private final CreateMpbsValidator validator;
  private final MpbsMapper mapper;
  private final MpbsService mpbsService;
  private final EventProducer eventProducer;
  private final MpbsVerificationService mpbsVerificationService;
  private final MpbsVerificationRetryService mpbsVerificationRetryService;
  private final MpbsVerificationRetryMapper retryMapper;

  @PutMapping(value = "/students/{student_id}/fees/{fee_id}/mpbs")
  public Mpbs crupdateMpbs(
      @PathVariable(name = "student_id") String studentId,
      @PathVariable(name = "fee_id") String feeId,
      @RequestBody CrupdateMpbs mpbsToSave) {
    validator.accept(studentId, feeId, mpbsToSave);
    school.hei.haapi.model.mpbs.Mpbs mappedMpbsToSave = mapper.toDomain(mpbsToSave);
    return mpbsVerificationService.sendVolaVerificationRequestAndSaveResult(mappedMpbsToSave);
  }

  @GetMapping(value = "/students/{student_id}/fees/{fee_id}/mpbs")
  public List<Mpbs> getMpbs(
      @PathVariable(name = "student_id") String studentId,
      @PathVariable(name = "fee_id") String feeId) {
    return mpbsService.getStudentMobilePaymentByFeeId(studentId, feeId).stream()
        .map(mapper::toRest)
        .toList();
  }

  @PostMapping(value = "/mpbs/verifications/retry")
  public MpbsVerificationRetryResult retryMpbsVerifications(
      @RequestBody(required = false) RetryMpbsVerification toRetry) {
    var mpbsIds = toRetry == null ? null : toRetry.getMpbsIds();
    var maxCount = toRetry == null ? null : toRetry.getMaxCount();
    return retryMapper.toRest(mpbsVerificationRetryService.retryVerifications(mpbsIds, maxCount));
  }

  @PostMapping(value = "/mpbs/verify", consumes = MULTIPART_FORM_DATA_VALUE)
  public List<Mpbs> verifyMpbs(@RequestPart(name = "file_to_upload") MultipartFile file)
      throws IOException {
    eventProducer.accept(
        List.of(
            VerifyMpbsByXlsEvent.builder()
                .fileKey(mpbsVerificationService.uploadXlsToS3(file))
                .verificationInstant(Instant.now())
                .build()));
    return List.of();
  }
}
