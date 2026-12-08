package school.hei.haapi.service;

import static java.time.Instant.now;
import static school.hei.haapi.endpoint.rest.model.FeeStatusEnum.LATE;
import static school.hei.haapi.endpoint.rest.model.FeeStatusEnum.UNPAID;
import static school.hei.haapi.endpoint.rest.model.MpbsStatus.FAILED;
import static school.hei.haapi.endpoint.rest.model.MpbsStatus.PENDING;
import static school.hei.haapi.endpoint.rest.model.MpbsStatus.SUCCESS;
import static school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome.ERROR;
import static school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome.FAILED_IN_PSP;
import static school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome.REFERENCE_NOT_FOUND_IN_PSP;
import static school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome.STILL_VERIFYING;
import static school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome.VERIFIED;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import school.hei.haapi.endpoint.rest.mapper.VolaMapper;
import school.hei.haapi.endpoint.rest.model.MpbsStatus;
import school.hei.haapi.endpoint.rest.model.MpbsVerificationRetryOutcome;
import school.hei.haapi.model.Fee;
import school.hei.haapi.model.dto.MpbsVerificationRetryDto;
import school.hei.haapi.model.exception.BadRequestException;
import school.hei.haapi.model.exception.NotFoundException;
import school.hei.haapi.model.mpbs.Mpbs;
import school.hei.haapi.model.psp.vola.api.VolaClient;
import school.hei.haapi.repository.MpbsRepository;

/**
 * Manually re-runs the PSP verification of mobile payments the scheduled verification left behind:
 * those still PENDING, and those already given up on as FAILED while their fee went LATE. A payment
 * whose transaction reference is unknown to the PSP is reported, never rewritten.
 */
@Service
@AllArgsConstructor
@Slf4j
public class MpbsVerificationRetryService {
  public static final int DEFAULT_MAX_COUNT = 50;
  public static final int HIGHEST_MAX_COUNT = 200;
  private static final List<MpbsStatus> RETRYABLE_STATUSES = List.of(PENDING, FAILED);

  private final MpbsRepository mpbsRepository;
  private final MpbsService mpbsService;
  private final FeeService feeService;
  private final VolaClient volaClient;
  private final VolaMapper volaMapper;

  public List<MpbsVerificationRetryDto> retryVerifications(List<String> mpbsIds, Integer maxCount) {
    var mpbsToRetry = findMpbsToRetry(mpbsIds, maxCount);
    log.info("Retrying the PSP verification of {} mobile payments", mpbsToRetry.size());
    return mpbsToRetry.stream().map(this::retryVerification).toList();
  }

  private List<Mpbs> findMpbsToRetry(List<String> mpbsIds, Integer maxCount) {
    if (mpbsIds == null || mpbsIds.isEmpty()) {
      return mpbsRepository.findVerificationsToRetry(
          RETRYABLE_STATUSES, PageRequest.of(0, boundedMaxCount(maxCount)));
    }
    return mpbsIds.stream().map(this::getRetryableById).toList();
  }

  private Mpbs getRetryableById(String mpbsId) {
    var mpbs =
        mpbsRepository
            .findById(mpbsId)
            .orElseThrow(() -> new NotFoundException("Mpbs not found #" + mpbsId));
    if (!RETRYABLE_STATUSES.contains(mpbs.getStatus())) {
      throw new BadRequestException(
          "Mpbs #" + mpbsId + " is " + mpbs.getStatus() + ", only PENDING or FAILED are retryable");
    }
    if (mpbs.getPspId() == null || mpbs.getPspId().isBlank()) {
      throw new BadRequestException(
          "Mpbs #" + mpbsId + " has no transaction reference, nothing to ask the PSP about");
    }
    return mpbs;
  }

  private int boundedMaxCount(Integer maxCount) {
    if (maxCount == null) {
      return DEFAULT_MAX_COUNT;
    }
    if (maxCount <= 0) {
      throw new BadRequestException("max_count must be positive but was " + maxCount);
    }
    return Math.min(maxCount, HIGHEST_MAX_COUNT);
  }

  private MpbsVerificationRetryDto retryVerification(Mpbs mpbs) {
    var previousStatus = mpbs.getStatus();
    try {
      var volaPayment =
          volaClient.get(
              volaMapper.toPspType(mpbs.getMobileMoneyType()),
              mpbs.getPspId(),
              mpbs.getStudent().getEmail());
      var mpbsFromVola =
          volaMapper.toMpbs(
              volaPayment, mpbs.getId(), mpbs.getStudent(), mpbs.getFee(), mpbs.getStatusHistory());
      return switch (mpbsFromVola.getStatus()) {
        case SUCCESS -> saveVerifiedPayment(mpbs, mpbsFromVola, previousStatus);
        case PENDING -> savePaymentStillBeingVerifiedByPsp(mpbs, previousStatus);
        case FAILED -> savePaymentRejectedByPsp(mpbs, previousStatus);
      };
    } catch (HttpClientErrorException e) {
      if (HttpStatus.NOT_FOUND.equals(e.getStatusCode())) {
        log.info(
            "Transaction reference {} is unknown to the PSP, mpbs {} is left untouched",
            mpbs.getPspId(),
            mpbs.getId());
        return unchanged(
            mpbs,
            previousStatus,
            REFERENCE_NOT_FOUND_IN_PSP,
            "Transaction reference " + mpbs.getPspId() + " does not exist in the PSP");
      }
      return errored(mpbs, previousStatus, e);
    } catch (RuntimeException e) {
      return errored(mpbs, previousStatus, e);
    }
  }

  private MpbsVerificationRetryDto saveVerifiedPayment(
      Mpbs mpbs, Mpbs mpbsFromVola, MpbsStatus previousStatus) {
    var amountInPsp = mpbsFromVola.getAmount();
    if (amountInPsp == null) {
      return unchanged(
          mpbs,
          previousStatus,
          ERROR,
          "PSP confirmed transaction " + mpbs.getPspId() + " but gave no amount");
    }

    mpbs.setAmount(amountInPsp);
    mpbs.setStatus(SUCCESS);
    mpbs.setSuccessfullyVerifiedOn(mpbsFromVola.getSuccessfullyVerifiedOn());
    mpbs.setPspOwnDatetimeVerification(mpbsFromVola.getPspOwnDatetimeVerification());
    mpbs.setLastVerificationDatetime(now());
    var verifiedMpbs = mpbsService.saveVerifiedSuccessfulPayment(mpbs);
    log.info("Mpbs {} was confirmed by the PSP while it was {}", mpbs.getId(), previousStatus);

    return new MpbsVerificationRetryDto(
        verifiedMpbs,
        previousStatus,
        SUCCESS,
        VERIFIED,
        "PSP confirmed a payment of " + amountInPsp + ", the fee has been debited");
  }

  private MpbsVerificationRetryDto savePaymentStillBeingVerifiedByPsp(
      Mpbs mpbs, MpbsStatus previousStatus) {
    mpbs.setStatus(PENDING);
    mpbs.setLastVerificationDatetime(now());
    var pendingMpbs = mpbsService.save(mpbs);
    var feeStatusBeforeRetry = pendingMpbs.getFee().getStatus();
    pendFeeWaitingForItsPayment(pendingMpbs.getFee());

    return new MpbsVerificationRetryDto(
        pendingMpbs,
        previousStatus,
        PENDING,
        STILL_VERIFYING,
        "PSP is still verifying the transaction, the fee was "
            + feeStatusBeforeRetry
            + " and is back to being verified");
  }

  private MpbsVerificationRetryDto savePaymentRejectedByPsp(Mpbs mpbs, MpbsStatus previousStatus) {
    if (FAILED.equals(previousStatus)) {
      return unchanged(
          mpbs, previousStatus, FAILED_IN_PSP, "PSP still rejects transaction " + mpbs.getPspId());
    }

    mpbs.setStatus(FAILED);
    mpbs.setLastVerificationDatetime(now());
    var failedMpbs = mpbsService.save(mpbs);

    return new MpbsVerificationRetryDto(
        failedMpbs,
        previousStatus,
        FAILED,
        FAILED_IN_PSP,
        "PSP rejected transaction " + mpbs.getPspId());
  }

  private void pendFeeWaitingForItsPayment(Fee fee) {
    if (!UNPAID.equals(fee.getStatus()) && !LATE.equals(fee.getStatus())) {
      return;
    }
    log.info("Fee {} is {}, pending it again while the PSP verifies", fee.getId(), fee.getStatus());
    feeService.pendFeeForMpbs(fee);
  }

  private MpbsVerificationRetryDto errored(
      Mpbs mpbs, MpbsStatus previousStatus, RuntimeException e) {
    log.error("Could not retry the verification of mpbs {}", mpbs.getId(), e);
    return unchanged(mpbs, previousStatus, ERROR, e.getMessage());
  }

  private MpbsVerificationRetryDto unchanged(
      Mpbs mpbs, MpbsStatus previousStatus, MpbsVerificationRetryOutcome outcome, String message) {
    return new MpbsVerificationRetryDto(mpbs, previousStatus, previousStatus, outcome, message);
  }
}
