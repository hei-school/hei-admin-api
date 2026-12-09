package school.hei.haapi.unit;

import static java.time.Instant.now;
import static java.time.ZoneOffset.UTC;
import static java.time.temporal.ChronoUnit.DAYS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static school.hei.haapi.endpoint.rest.model.FeeStatusEnum.LATE;
import static school.hei.haapi.endpoint.rest.model.FeeStatusEnum.PAID;
import static school.hei.haapi.endpoint.rest.model.MpbsStatus.FAILED;
import static school.hei.haapi.endpoint.rest.model.MpbsStatus.PENDING;
import static school.hei.haapi.endpoint.rest.model.MpbsStatus.SUCCESS;
import static school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome.ERROR;
import static school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome.FAILED_IN_PSP;
import static school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome.REFERENCE_NOT_FOUND_IN_PSP;
import static school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome.STILL_VERIFYING;
import static school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome.VERIFIED;
import static school.hei.haapi.model.psp.vola.api.gen.client.model.Payment.VerificationStatusEnum.SUCCEEDED;
import static school.hei.haapi.model.psp.vola.api.gen.client.model.Payment.VerificationStatusEnum.VERIFYING;
import static school.hei.haapi.model.psp.vola.api.gen.client.model.PspPayment.PspTypeEnum.ORANGE_MONEY;
import static school.hei.haapi.service.MpbsVerificationRetryService.DEFAULT_MAX_COUNT;
import static school.hei.haapi.service.MpbsVerificationRetryService.HIGHEST_MAX_COUNT;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import school.hei.haapi.endpoint.rest.mapper.VolaMapper;
import school.hei.haapi.endpoint.rest.model.FeeStatusEnum;
import school.hei.haapi.endpoint.rest.model.MobileMoneyType;
import school.hei.haapi.endpoint.rest.model.MpbsStatus;
import school.hei.haapi.model.Fee;
import school.hei.haapi.model.User;
import school.hei.haapi.model.exception.BadRequestException;
import school.hei.haapi.model.exception.NotFoundException;
import school.hei.haapi.model.mpbs.Mpbs;
import school.hei.haapi.model.psp.vola.api.VolaClient;
import school.hei.haapi.model.psp.vola.api.gen.client.model.Payment;
import school.hei.haapi.model.psp.vola.api.gen.client.model.Payment.VerificationStatusEnum;
import school.hei.haapi.model.psp.vola.api.gen.client.model.PspPayment;
import school.hei.haapi.repository.MpbsRepository;
import school.hei.haapi.service.FeeService;
import school.hei.haapi.service.MpbsService;
import school.hei.haapi.service.MpbsVerificationRetryService;

class MpbsVerificationRetryTest {
  private static final String PSP_ID = "MP260101.0000.B00000";
  private static final String STUDENT_EMAIL = "dummy@gmail.com";

  MpbsRepository mpbsRepositoryMock = mock();
  MpbsService mpbsServiceMock = mock();
  FeeService feeServiceMock = mock();
  VolaClient volaClientMock = mock();
  MpbsVerificationRetryService subject =
      new MpbsVerificationRetryService(
          mpbsRepositoryMock, mpbsServiceMock, feeServiceMock, volaClientMock, new VolaMapper());

  @Test
  void retry_debits_the_fee_of_a_payment_the_psp_confirms() {
    var mpbs = someMpbs("mpbs1", PSP_ID, FAILED, LATE);
    when(mpbsRepositoryMock.findVerificationsToRetry(anyList(), any())).thenReturn(List.of(mpbs));
    when(volaClientMock.get(ORANGE_MONEY, PSP_ID, STUDENT_EMAIL))
        .thenReturn(volaPayment(SUCCEEDED, 10000));
    when(mpbsServiceMock.saveVerifiedSuccessfulPayment(any(Mpbs.class))).thenReturn(mpbs);

    var retries = subject.retryVerifications(null, null);

    var savedMpbsCaptor = ArgumentCaptor.forClass(Mpbs.class);
    verify(mpbsServiceMock, times(1)).saveVerifiedSuccessfulPayment(savedMpbsCaptor.capture());
    var savedMpbs = savedMpbsCaptor.getValue();
    assertEquals(SUCCESS, savedMpbs.getStatus());
    assertEquals(10000, savedMpbs.getAmount());
    assertEquals(1, retries.size());
    assertEquals(VERIFIED, retries.getFirst().outcome());
    assertEquals(FAILED, retries.getFirst().previousStatus());
    assertEquals(SUCCESS, retries.getFirst().newStatus());
  }

  @Test
  void retry_pends_back_a_late_fee_while_the_psp_is_still_verifying() {
    var mpbs = someMpbs("mpbs1", PSP_ID, FAILED, LATE);
    when(mpbsRepositoryMock.findVerificationsToRetry(anyList(), any())).thenReturn(List.of(mpbs));
    when(volaClientMock.get(ORANGE_MONEY, PSP_ID, STUDENT_EMAIL))
        .thenReturn(volaPayment(VERIFYING, null));
    when(mpbsServiceMock.save(any(Mpbs.class))).thenAnswer(invocation -> invocation.getArgument(0));

    var retries = subject.retryVerifications(null, null);

    var savedMpbsCaptor = ArgumentCaptor.forClass(Mpbs.class);
    verify(mpbsServiceMock, times(1)).save(savedMpbsCaptor.capture());
    assertEquals(PENDING, savedMpbsCaptor.getValue().getStatus());
    verify(mpbsServiceMock, never()).saveVerifiedSuccessfulPayment(any(Mpbs.class));
    verify(feeServiceMock, times(1)).pendFeeForMpbs(mpbs.getFee());
    assertEquals(STILL_VERIFYING, retries.getFirst().outcome());
    assertEquals(PENDING, retries.getFirst().newStatus());
  }

  @Test
  void retry_does_not_pend_back_an_already_paid_fee() {
    var mpbs = someMpbs("mpbs1", PSP_ID, FAILED, PAID);
    when(mpbsRepositoryMock.findVerificationsToRetry(anyList(), any())).thenReturn(List.of(mpbs));
    when(volaClientMock.get(ORANGE_MONEY, PSP_ID, STUDENT_EMAIL))
        .thenReturn(volaPayment(VERIFYING, null));
    when(mpbsServiceMock.save(any(Mpbs.class))).thenAnswer(invocation -> invocation.getArgument(0));

    var retries = subject.retryVerifications(null, null);

    verify(feeServiceMock, never()).pendFeeForMpbs(any(Fee.class));
    assertEquals(STILL_VERIFYING, retries.getFirst().outcome());
  }

  @Test
  void retry_leaves_untouched_a_reference_the_psp_does_not_know() {
    var mpbs = someMpbs("mpbs1", PSP_ID, FAILED, LATE);
    when(mpbsRepositoryMock.findVerificationsToRetry(anyList(), any())).thenReturn(List.of(mpbs));
    when(volaClientMock.get(ORANGE_MONEY, PSP_ID, STUDENT_EMAIL))
        .thenThrow(new HttpClientErrorException(HttpStatus.NOT_FOUND));

    var retries = subject.retryVerifications(null, null);

    verify(mpbsServiceMock, never()).save(any(Mpbs.class));
    verify(mpbsServiceMock, never()).saveVerifiedSuccessfulPayment(any(Mpbs.class));
    verify(feeServiceMock, never()).pendFeeForMpbs(any(Fee.class));
    assertEquals(REFERENCE_NOT_FOUND_IN_PSP, retries.getFirst().outcome());
    assertEquals(FAILED, retries.getFirst().newStatus());
  }

  @Test
  void retry_fails_a_pending_payment_the_psp_rejects() {
    var mpbs = someMpbs("mpbs1", PSP_ID, PENDING, LATE);
    when(mpbsRepositoryMock.findVerificationsToRetry(anyList(), any())).thenReturn(List.of(mpbs));
    when(volaClientMock.get(ORANGE_MONEY, PSP_ID, STUDENT_EMAIL))
        .thenReturn(volaPayment(VerificationStatusEnum.FAILED, 5000));
    when(mpbsServiceMock.save(any(Mpbs.class))).thenAnswer(invocation -> invocation.getArgument(0));

    var retries = subject.retryVerifications(null, null);

    var savedMpbsCaptor = ArgumentCaptor.forClass(Mpbs.class);
    verify(mpbsServiceMock, times(1)).save(savedMpbsCaptor.capture());
    assertEquals(FAILED, savedMpbsCaptor.getValue().getStatus());
    verify(feeServiceMock, never()).pendFeeForMpbs(any(Fee.class));
    assertEquals(FAILED_IN_PSP, retries.getFirst().outcome());
  }

  @Test
  void retry_of_an_already_failed_payment_the_psp_still_rejects_saves_nothing() {
    var mpbs = someMpbs("mpbs1", PSP_ID, FAILED, LATE);
    when(mpbsRepositoryMock.findVerificationsToRetry(anyList(), any())).thenReturn(List.of(mpbs));
    when(volaClientMock.get(ORANGE_MONEY, PSP_ID, STUDENT_EMAIL))
        .thenReturn(volaPayment(VerificationStatusEnum.FAILED, 5000));

    var retries = subject.retryVerifications(null, null);

    verify(mpbsServiceMock, never()).save(any(Mpbs.class));
    assertEquals(FAILED_IN_PSP, retries.getFirst().outcome());
  }

  @Test
  void retry_reports_a_broken_payment_without_giving_up_on_the_others() {
    var broken = someMpbs("broken", "MP260101.0000.B00001", FAILED, LATE);
    var confirmed = someMpbs("confirmed", PSP_ID, FAILED, LATE);
    when(mpbsRepositoryMock.findVerificationsToRetry(anyList(), any()))
        .thenReturn(List.of(broken, confirmed));
    when(volaClientMock.get(ORANGE_MONEY, "MP260101.0000.B00001", STUDENT_EMAIL))
        .thenThrow(new RuntimeException("Vola API unreachable"));
    when(volaClientMock.get(ORANGE_MONEY, PSP_ID, STUDENT_EMAIL))
        .thenReturn(volaPayment(SUCCEEDED, 10000));
    when(mpbsServiceMock.saveVerifiedSuccessfulPayment(any(Mpbs.class))).thenReturn(confirmed);

    var retries = subject.retryVerifications(null, null);

    assertEquals(2, retries.size());
    assertEquals(ERROR, retries.getFirst().outcome());
    assertEquals("Vola API unreachable", retries.getFirst().message());
    assertEquals(VERIFIED, retries.get(1).outcome());
  }

  @Test
  void retry_reports_an_error_when_the_psp_confirms_without_an_amount() {
    var mpbs = someMpbs("mpbs1", PSP_ID, FAILED, LATE);
    when(mpbsRepositoryMock.findVerificationsToRetry(anyList(), any())).thenReturn(List.of(mpbs));
    when(volaClientMock.get(ORANGE_MONEY, PSP_ID, STUDENT_EMAIL))
        .thenReturn(volaPayment(SUCCEEDED, null));

    var retries = subject.retryVerifications(null, null);

    verify(mpbsServiceMock, never()).saveVerifiedSuccessfulPayment(any(Mpbs.class));
    assertEquals(ERROR, retries.getFirst().outcome());
  }

  @Test
  void retry_bounds_how_many_payments_it_takes() {
    when(mpbsRepositoryMock.findVerificationsToRetry(anyList(), any())).thenReturn(List.of());
    var pageableCaptor = ArgumentCaptor.forClass(Pageable.class);

    subject.retryVerifications(null, null);
    subject.retryVerifications(null, 10);
    subject.retryVerifications(null, HIGHEST_MAX_COUNT + 1);

    verify(mpbsRepositoryMock, times(3))
        .findVerificationsToRetry(anyList(), pageableCaptor.capture());
    var pageables = pageableCaptor.getAllValues();
    assertEquals(DEFAULT_MAX_COUNT, pageables.get(0).getPageSize());
    assertEquals(10, pageables.get(1).getPageSize());
    assertEquals(HIGHEST_MAX_COUNT, pageables.get(2).getPageSize());
  }

  @Test
  void retry_rejects_a_max_count_that_is_not_positive() {
    assertThrows(BadRequestException.class, () -> subject.retryVerifications(null, 0));
    verify(mpbsRepositoryMock, never()).findVerificationsToRetry(anyList(), any());
  }

  @Test
  void retry_of_explicit_payments_rejects_what_cannot_be_retried() {
    var successful = someMpbs("successful", PSP_ID, SUCCESS, PAID);
    var withoutReference = someMpbs("withoutReference", null, FAILED, LATE);
    when(mpbsRepositoryMock.findById("successful")).thenReturn(Optional.of(successful));
    when(mpbsRepositoryMock.findById("withoutReference")).thenReturn(Optional.of(withoutReference));
    when(mpbsRepositoryMock.findById("unknown")).thenReturn(Optional.empty());
    var successfulIds = List.of("successful");
    var withoutReferenceIds = List.of("withoutReference");
    var unknownIds = List.of("unknown");

    assertThrows(BadRequestException.class, () -> subject.retryVerifications(successfulIds, null));
    assertThrows(
        BadRequestException.class, () -> subject.retryVerifications(withoutReferenceIds, null));
    assertThrows(NotFoundException.class, () -> subject.retryVerifications(unknownIds, null));
    verify(volaClientMock, never()).get(any(), any(), any());
  }

  @Test
  void retry_of_an_explicit_payment_does_not_go_through_the_stale_query() {
    var mpbs = someMpbs("mpbs1", PSP_ID, FAILED, LATE);
    when(mpbsRepositoryMock.findById("mpbs1")).thenReturn(Optional.of(mpbs));
    when(volaClientMock.get(ORANGE_MONEY, PSP_ID, STUDENT_EMAIL))
        .thenReturn(volaPayment(SUCCEEDED, 10000));
    when(mpbsServiceMock.saveVerifiedSuccessfulPayment(any(Mpbs.class))).thenReturn(mpbs);

    var retries = subject.retryVerifications(List.of("mpbs1"), null);

    verify(mpbsRepositoryMock, never()).findVerificationsToRetry(anyList(), any());
    assertEquals(VERIFIED, retries.getFirst().outcome());
  }

  private static Mpbs someMpbs(
      String id, String pspId, MpbsStatus status, FeeStatusEnum feeStatus) {
    var student = User.builder().email(STUDENT_EMAIL).build();
    var fee = Fee.builder().id("feeId").student(student).status(feeStatus).build();
    return Mpbs.builder()
        .id(id)
        .pspId(pspId)
        .mobileMoneyType(MobileMoneyType.ORANGE_MONEY)
        .student(student)
        .fee(fee)
        .status(status)
        .statusHistory(List.of())
        .build();
  }

  private static Payment volaPayment(VerificationStatusEnum status, Integer amount) {
    return Payment.builder()
        .pspPayment(PspPayment.builder().pspType(ORANGE_MONEY).id(PSP_ID).amount(amount).build())
        .verificationStatus(status)
        .lastPspVerificationInstant(now().atOffset(UTC))
        .creationInstant(now().minus(1, DAYS).atOffset(UTC))
        .build();
  }
}
