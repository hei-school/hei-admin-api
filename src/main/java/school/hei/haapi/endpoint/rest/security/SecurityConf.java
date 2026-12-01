package school.hei.haapi.endpoint.rest.security;

import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.OPTIONS;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;
import static org.springframework.security.web.util.matcher.AntPathRequestMatcher.antMatcher;
import static school.hei.haapi.endpoint.rest.security.model.Role.ADMIN;
import static school.hei.haapi.endpoint.rest.security.model.Role.MANAGER;
import static school.hei.haapi.endpoint.rest.security.model.Role.MONITOR;
import static school.hei.haapi.endpoint.rest.security.model.Role.ORGANIZER;
import static school.hei.haapi.endpoint.rest.security.model.Role.STAFF_MEMBER;
import static school.hei.haapi.endpoint.rest.security.model.Role.STUDENT;
import static school.hei.haapi.endpoint.rest.security.model.Role.TEACHER;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.AbstractUserDetailsAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.servlet.HandlerExceptionResolver;
import school.hei.haapi.model.exception.ForbiddenException;
import school.hei.haapi.repository.ComplaintAssigneeRepository;
import school.hei.haapi.repository.ComplaintRepository;
import school.hei.haapi.repository.CorRepository;
import school.hei.haapi.service.CourseAssignmentService;
import school.hei.haapi.service.MonitoringStudentService;

@Configuration
@Slf4j
@EnableWebSecurity
public class SecurityConf {
  private static final String AUTHORIZATION_HEADER = "Authorization";
  private static final String SMS_CONTACTS_BY_ID_PATH = "/sms-contacts/*";
  private static final String SMS_CONTACT_GROUPS_PATH = "/sms-contact-groups";
  private static final String SMS_CONTACT_GROUPS_BY_ID_PATH = "/sms-contact-groups/*";
  private static final String SMS_CONTACT_GROUP_MEMBER_PATH = "/sms-contact-groups/*/members/*";
  private static final String SMS_CAMPAIGNS_PATH = "/sms-campaigns";
  private static final String SMS_CAMPAIGNS_BY_CONTACTS_PATH = "/sms-campaigns/by-contacts";
  private static final String SMS_CAMPAIGNS_BY_MANUAL_NUMBERS_PATH =
      "/sms-campaigns/by-manual-numbers";
  private static final String SMS_CAMPAIGNS_BY_GROUPS_PATH = "/sms-campaigns/by-groups";
  private static final String SMS_CAMPAIGNS_BY_FILE_PATH = "/sms-campaigns/by-file";
  private static final String COMPLAINTS_PATH = "/complaints";
  private static final String COMPLAINTS_BY_ID_PATH = "/complaints/*";
  private static final String COMPLAINTS_STATUS_PATH = "/complaints/*/status";
  private static final String COMPLAINTS_HISTORY_PATH = "/complaints/*/history";
  private static final String COMPLAINTS_ATTACHMENTS_PATH = "/complaints/*/attachments";
  private static final String COMPLAINTS_ATTACHMENTS_RAW_PATH = "/complaints/*/attachments/raw";
  private static final String STUDENTS_COMPLAINTS_PATH = "/students/*/complaints";
  private static final String COMPLAINT_ROUTINGS_PATH = "/complaint-routings";
  private static final String TIMETABLE_TEMPLATE_PATH = "/timetable/template";
  private static final String TIMETABLE_IMPORTS_PATH = "/timetable/imports";
  private static final String TIMETABLE_IMPORT_BY_ID_PATH = "/timetable/imports/*";
  private static final String TIMETABLE_IMPORT_FILE_PATH = "/timetable/imports/*/file";
  private static final String TIMETABLE_IMPORT_PUBLICATION_PATH =
      "/timetable/imports/*/publication";
  private static final String TIMETABLE_VERSIONS_PATH = "/timetable/versions";
  private static final String TIMETABLE_VERSION_BY_ID_PATH = "/timetable/versions/*";
  private static final String TIMETABLE_VERSION_CHANGES_PATH = "/timetable/versions/*/changes";
  private static final String TIMETABLE_ROLLBACK_PREVIEW_PATH = "/timetable/rollback_preview";
  private static final String TIMETABLE_ROLLBACKS_PATH = "/timetable/rollbacks";
  private static final String COMPLAINTS_STRING_BEFORE_ID = "complaints";
  static final RequestMatcher PUBLIC_BADGE = new AntPathRequestMatcher("/badges/*", GET.name());
  private final CourseAssignmentService courseAssignmentService;
  private final MonitoringStudentService monitoringStudentService;
  private final AbstractUserDetailsAuthenticationProvider authProvider;
  private final HandlerExceptionResolver exceptionResolver;
  private final CorRepository corRepository;
  private final ComplaintRepository complaintRepository;
  private final ComplaintAssigneeRepository complaintAssigneeRepository;
  private final FeesOnlyFilter feesOnlyFilter;

  public SecurityConf(
      CasdoorAuthProvider authProvider,
      @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver,
      CourseAssignmentService courseAssignmentService,
      MonitoringStudentService monitoringStudentService,
      CorRepository corRepository,
      ComplaintRepository complaintRepository,
      ComplaintAssigneeRepository complaintAssigneeRepository,
      FeesOnlyFilter feesOnlyFilter) {
    this.authProvider = authProvider;
    this.exceptionResolver = exceptionResolver;
    this.courseAssignmentService = courseAssignmentService;
    this.monitoringStudentService = monitoringStudentService;
    this.corRepository = corRepository;
    this.complaintRepository = complaintRepository;
    this.complaintAssigneeRepository = complaintAssigneeRepository;
    this.feesOnlyFilter = feesOnlyFilter;
  }

  @Bean
  public AuthenticationManager authenticationManager() {
    return new ProviderManager(authProvider);
  }

  @Bean
  public SecurityFilterChain configure(HttpSecurity httpSecurity) throws Exception {
    // @formatter:off
    AntPathRequestMatcher nonAccessibleBySuspendedUserPath =
        antMatcher(GET, "/non-accessible-by-suspended");
    httpSecurity
        .exceptionHandling(
            exceptionHandlingConfigurer ->
                exceptionHandlingConfigurer
                    .authenticationEntryPoint(
                        // note(spring-exception)
                        // https://stackoverflow.com/questions/59417122/how-to-handle-usernamenotfoundexception-spring-security
                        // issues like when a user tries to access a resource
                        // without appropriate authentication elements
                        (req, res, e) ->
                            exceptionResolver.resolveException(
                                req, res, null, forbiddenWithRemoteInfo(req)))
                    .accessDeniedHandler(
                        // note(spring-exception): issues like when a user not having required roles
                        (req, res, e) ->
                            exceptionResolver.resolveException(
                                req, res, null, forbiddenWithRemoteInfo(req))))

        // authenticate
        .authenticationProvider(authProvider)
        .addFilterBefore(feesOnlyFilter, AnonymousAuthenticationFilter.class)
        .addFilterBefore(
            bearerFilter(
                new OrRequestMatcher(
                    antMatcher(GET, "/whoami"),
                    antMatcher(GET, "/staff_members"),
                    antMatcher(PUT, "/staff_members"),
                    antMatcher(GET, "/staff_members/raw/xlsx"),
                    antMatcher(PUT, "/staff_members/*"),
                    antMatcher(GET, "/staff_members/*"),
                    antMatcher(GET, "/teachers/announcements"),
                    antMatcher(GET, "/students/announcements"),
                    antMatcher(GET, "/students/announcements/*"),
                    antMatcher(GET, "/announcements"),
                    antMatcher(GET, "/announcements/*"),
                    antMatcher(PUT, "/announcements/*/reaction"),
                    antMatcher(POST, "/announcements"),
                    antMatcher(POST, "/school/files/raw"),
                    antMatcher(GET, "/school/files"),
                    antMatcher(GET, "/school/files/*"),
                    antMatcher(GET, "/school/files/share_link"),
                    antMatcher(POST, "/students/import"),
                    antMatcher(GET, "/students/import/template"),
                    antMatcher(GET, "/students/*/work_files"),
                    antMatcher(GET, "/students/*/work_files/*"),
                    antMatcher(POST, "/students/*/group_flows"),
                    antMatcher(GET, "/students/*/group_flows"),
                    antMatcher(PUT, "/group_flows/*"),
                    antMatcher(GET, "/students/*/work_files"),
                    antMatcher(GET, "/students/*/work_files/*"),
                    antMatcher(POST, "/students/*/work_files/raw"),
                    antMatcher(POST, "/users/*/files/raw"),
                    antMatcher(GET, "/users/*/files"),
                    antMatcher(GET, "/users/*/files/*"),
                    antMatcher(GET, "/monitors/*"),
                    antMatcher(PUT, "/monitors/*"),
                    antMatcher(POST, "/students/*/picture/raw"),
                    antMatcher(POST, "/teachers/*/picture/raw"),
                    antMatcher(POST, "/managers/*/picture/raw"),
                    antMatcher(POST, "/admins/*/picture/raw"),
                    antMatcher(POST, "/staff_members/*/picture/raw"),
                    antMatcher(GET, "/students"),
                    antMatcher(PUT, "/students"),
                    antMatcher(PUT, "/fees"),
                    antMatcher(GET, "/fees"),
                    antMatcher(GET, "/fees/raw"),
                    antMatcher(GET, "/fees/stats"),
                    antMatcher(GET, "/fees/advanced-stats"),
                    antMatcher(POST, "/fees/advanced-stats-generate"),
                    antMatcher(GET, "/fees/export"),
                    antMatcher(GET, "/fees/advanced-stats/export"),
                    antMatcher(PUT, "/fees/payments/receipts/raw"),
                    antMatcher(GET, "/fees/*"),
                    antMatcher(POST, "/mpbs/verify"),
                    antMatcher(GET, "/cors"),
                    antMatcher(GET, "/cors/*"),
                    antMatcher(POST, "/cors/*/comment"),
                    antMatcher(GET, "/students/*/cors"),
                    antMatcher(PUT, "/students/*/cors"),
                    antMatcher(GET, COMPLAINTS_PATH),
                    antMatcher(POST, COMPLAINTS_PATH),
                    antMatcher(GET, COMPLAINTS_BY_ID_PATH),
                    antMatcher(PUT, "/complaints/*/assignees"),
                    antMatcher(PUT, COMPLAINTS_STATUS_PATH),
                    antMatcher(GET, COMPLAINTS_HISTORY_PATH),
                    antMatcher(GET, COMPLAINTS_ATTACHMENTS_PATH),
                    antMatcher(POST, COMPLAINTS_ATTACHMENTS_RAW_PATH),
                    antMatcher(GET, STUDENTS_COMPLAINTS_PATH),
                    antMatcher(GET, COMPLAINT_ROUTINGS_PATH),
                    antMatcher(POST, COMPLAINT_ROUTINGS_PATH),
                    antMatcher(GET, "/complaint-routings/last"),
                    antMatcher(POST, "/documenso-templates/sync"),
                    antMatcher(GET, "/documenso-templates"),
                    antMatcher(POST, "/documenso-documents"),
                    antMatcher(POST, "/promotions/*/documenso-documents"),
                    antMatcher(GET, "/promotions/*/documenso-documents"),
                    antMatcher(GET, "/monitors/*/documenso-documents"),
                    antMatcher(GET, "/documenso-documents/*/signing-token"),
                    antMatcher(GET, "/documenso-documents/*/file-url"),
                    antMatcher(GET, "/sms-contacts"),
                    antMatcher(GET, SMS_CONTACTS_BY_ID_PATH),
                    antMatcher(DELETE, SMS_CONTACTS_BY_ID_PATH),
                    antMatcher(POST, "/sms-contacts/*/messages"),
                    antMatcher(GET, SMS_CONTACT_GROUPS_PATH),
                    antMatcher(POST, SMS_CONTACT_GROUPS_PATH),
                    antMatcher(GET, SMS_CONTACT_GROUPS_BY_ID_PATH),
                    antMatcher(PUT, SMS_CONTACT_GROUPS_BY_ID_PATH),
                    antMatcher(DELETE, SMS_CONTACT_GROUPS_BY_ID_PATH),
                    antMatcher(POST, SMS_CONTACT_GROUP_MEMBER_PATH),
                    antMatcher(DELETE, SMS_CONTACT_GROUP_MEMBER_PATH),
                    antMatcher(GET, "/sms-balance"),
                    antMatcher(POST, SMS_CAMPAIGNS_BY_CONTACTS_PATH),
                    antMatcher(POST, SMS_CAMPAIGNS_BY_MANUAL_NUMBERS_PATH),
                    antMatcher(POST, SMS_CAMPAIGNS_BY_GROUPS_PATH),
                    antMatcher(POST, SMS_CAMPAIGNS_BY_FILE_PATH),
                    antMatcher(GET, SMS_CAMPAIGNS_PATH),
                    antMatcher(GET, "/sms-campaigns/*"),
                    antMatcher(GET, "/sms-campaigns/*/logs"),
                    antMatcher(PUT, "/students/*/fees/*/mpbs"),
                    antMatcher(GET, "/students/*/fees/*/mpbs"),
                    antMatcher(GET, "/students/*/fees/*/mpbs/verifications"),
                    antMatcher(GET, "/students/*/fees/*"),
                    antMatcher(GET, "/students/*/fees/*/payments/*/receipt/raw"),
                    antMatcher(DELETE, "/students/*/fees/*"),
                    antMatcher(PATCH, "/students/*/fees/*"),
                    antMatcher(PATCH, "/students/*/fees/*/archive-status"),
                    antMatcher(GET, "/students/*/fees/*/payments"),
                    antMatcher(POST, "/students/*/fees/*/payments"),
                    antMatcher(DELETE, "/students/*/fees/*/payments/*"),
                    antMatcher(PATCH, "/students/payments/validate"),
                    antMatcher(PATCH, "/students/payments/reject"),
                    antMatcher(GET, "/students/credit-payments"),
                    antMatcher(GET, "/students/{student_id}/credit"),
                    antMatcher(GET, "/students/{student_id}/credit-transactions"),
                    antMatcher(GET, "/students/*/fees"),
                    antMatcher(POST, "/students/*/fees"),
                    antMatcher(PUT, "/students/*/fees"),
                    antMatcher(GET, "/students/*"),
                    antMatcher(GET, "/students/*/level"),
                    antMatcher(GET, "/students/*/retake_exams"),
                    antMatcher(PUT, "/students/**"),
                    antMatcher(GET, "/students/*/grades"),
                    antMatcher(GET, "/students/*/courses/*/grades"),
                    antMatcher(GET, "/students/*/status-checks"),
                    antMatcher(POST, "/students/*/status-check"),
                    antMatcher(PATCH, "/students/*/status-checks/*"),
                    antMatcher(GET, "/status-checks"),
                    antMatcher(GET, "/monitors"),
                    antMatcher(PUT, "/monitors"),
                    antMatcher(GET, "/monitors/link"),
                    antMatcher(POST, "/monitors/link"),
                    antMatcher(PUT, "/monitors/*/students"),
                    antMatcher(GET, "/monitors/*/students"),
                    antMatcher(GET, "/monitors/*/students/*"),
                    antMatcher(GET, "/teachers"),
                    antMatcher(GET, "/teachers/*"),
                    antMatcher(GET, "/students/*/scholarship_certificate/raw"),
                    antMatcher(GET, "/students/badges/raw"),
                    antMatcher(GET, "/students/*/badge"),
                    antMatcher(GET, "/badges/*/student"),
                    antMatcher(PUT, "/badges/**"),
                    antMatcher(PUT, "/students/**"),
                    antMatcher(GET, "/fees/templates"),
                    antMatcher(PUT, "/fees/templates/*"),
                    antMatcher(GET, "/fees/templates/*"),
                    antMatcher(GET, "/feeTemplates"),
                    antMatcher(PUT, "/feeTemplates"),
                    antMatcher(GET, "/feeTemplates/*/content"),
                    antMatcher(PUT, "/feeTemplates/*/content"),
                    antMatcher(PUT, "/feeCreationJobs"),
                    antMatcher(GET, "/feeCreationJobs"),
                    antMatcher(GET, "/feeCreationJobs/*"),
                    antMatcher(GET, "/feeCreationJobs/*/students"),
                    antMatcher(GET, "/teachers"),
                    antMatcher(GET, "/teachers/*"),
                    antMatcher(GET, "/teachers/**"),
                    antMatcher(PUT, "/teachers/*"),
                    antMatcher(PUT, "/teachers/**"),
                    antMatcher(PUT, "/managers/*"),
                    antMatcher(GET, "/managers/*"),
                    antMatcher(PUT, "/admins/*"),
                    antMatcher(GET, "/admins/*"),
                    antMatcher(GET, "/managers/**"),
                    antMatcher(GET, "/groups"),
                    antMatcher(GET, "/groups/*"),
                    antMatcher(GET, "/groups/*/course_assignments"),
                    antMatcher(GET, "/groups/*/course_assignments/*"),
                    antMatcher(PUT, "/groups/*/course_assignments/*"),
                    antMatcher(GET, "/teachers/*/course_assignments"),
                    antMatcher(PUT, "/teachers/*/course_assignments"),
                    antMatcher(PUT, "/groups/*/course_assignments/*/exams"),
                    antMatcher(GET, "/groups/*/course_assignments/*/exams"),
                    antMatcher(GET, "/groups/*/course_assignments/*/exams/*"),
                    antMatcher(GET, "/course_assignments/*/exams/*"),
                    antMatcher(GET, "/groups/*/course_assignments/*/exams/*/grades"),
                    antMatcher(GET, "/groups/*/course_assignments/*/exams/*/students/*/grade"),
                    antMatcher(GET, "/course_assignments"),
                    antMatcher(PUT, "/course_assignments"),
                    antMatcher(GET, "/course_assignments/*/exams"),
                    antMatcher(PUT, "/course_assignments/*/exams"),
                    antMatcher(GET, "/exams"),
                    antMatcher(GET, "/exams/*"),
                    antMatcher(GET, "/exams/*/grades"),
                    antMatcher(POST, "/exams/*/grades"),
                    antMatcher(POST, "/exams/*/grades/update"),
                    antMatcher(POST, "/exams/*/grades/import"),
                    antMatcher(GET, "/exams/*/grades/import/template"),
                    antMatcher(POST, "/exams/*/grades/import/update"),
                    antMatcher(GET, "/exams/*/grade/stats"),
                    antMatcher(PUT, "/exams"),
                    antMatcher(GET, "/exams/*/students/*/grade"),
                    antMatcher(POST, "/exams/*/students/*/grade"),
                    antMatcher(POST, "/exams/*/students/*/grade/update"),
                    antMatcher(GET, "/grades/*/history"),
                    antMatcher(GET, "/event_participants"),
                    antMatcher(GET, "/groups/*/students"),
                    antMatcher(GET, "/groups/*/students/raw"),
                    antMatcher(GET, "/groups/**"),
                    antMatcher(PUT, "/groups/**"),
                    antMatcher(GET, "/courses"),
                    antMatcher(PUT, "/courses"),
                    antMatcher(PUT, "/courses/**"),
                    antMatcher(GET, "/courses/*"),
                    antMatcher(GET, "/courses/*/course_assignments"),
                    antMatcher(GET, "/courses/*/exams"),
                    antMatcher(GET, "/courses/*/exams/*"),
                    antMatcher(GET, "/courses/*/exams/*/details"),
                    antMatcher(GET, "/courses/*/exams/*/participants/*"),
                    antMatcher(GET, "/courses/*/student/*/exams/grades"),
                    antMatcher(GET, "/students/*/courses"),
                    antMatcher(GET, "/students/*/yearly_results/*"),
                    antMatcher(GET, "/students/*/yearly_results/*/transcript"),
                    antMatcher(GET, "/students/*/results_summary"),
                    antMatcher(GET, "/students/*/results_summary_transcript"),
                    antMatcher(GET, "/students/*/attendance"),
                    antMatcher(GET, "/comments"),
                    antMatcher(GET, "/students/*/comments"),
                    antMatcher(POST, "/students/*/comments"),
                    antMatcher(GET, "/students/result_overviews"),
                    antMatcher(GET, "/students/result_overviews/raw/xlsx"),
                    antMatcher(GET, "/promotions/*/yearly_results/raw/xlsx"),
                    antMatcher(GET, "/events/students/*/stats"),
                    antMatcher(PUT, "/events"),
                    antMatcher(GET, "/events/stats"),
                    antMatcher(GET, "/events/*"),
                    antMatcher(DELETE, "/events/*"),
                    antMatcher(GET, "/events/*/participants"),
                    antMatcher(PUT, "/events/*/participants"),
                    antMatcher(GET, "/events/*/stats"),
                    antMatcher(GET, TIMETABLE_TEMPLATE_PATH),
                    antMatcher(GET, TIMETABLE_IMPORTS_PATH),
                    antMatcher(POST, TIMETABLE_IMPORTS_PATH),
                    antMatcher(GET, TIMETABLE_IMPORT_BY_ID_PATH),
                    antMatcher(GET, TIMETABLE_IMPORT_FILE_PATH),
                    antMatcher(POST, TIMETABLE_IMPORT_PUBLICATION_PATH),
                    antMatcher(GET, TIMETABLE_VERSIONS_PATH),
                    antMatcher(GET, TIMETABLE_VERSION_BY_ID_PATH),
                    antMatcher(GET, TIMETABLE_VERSION_CHANGES_PATH),
                    antMatcher(GET, TIMETABLE_ROLLBACK_PREVIEW_PATH),
                    antMatcher(POST, TIMETABLE_ROLLBACKS_PATH),
                    antMatcher(GET, "/promotions"),
                    antMatcher(PUT, "/promotions"),
                    antMatcher(GET, "/promotions/*"),
                    antMatcher(GET, "/promotions/*/students"),
                    antMatcher(PUT, "/promotions/*/groups"),
                    antMatcher(GET, "/attendance"),
                    antMatcher(GET, "/event/*/students/raw/xlsx"),
                    antMatcher(GET, "/promotion/*/students/raw/xlsx"),
                    antMatcher(GET, "/students/raw/xlsx"),
                    antMatcher(POST, "/attendance/movement"),
                    antMatcher(GET, "/letters"),
                    antMatcher(GET, "/students/letters"),
                    antMatcher(PUT, "/letters"),
                    antMatcher(GET, "/letters/*"),
                    antMatcher(GET, "/students/letters/stats"),
                    antMatcher(GET, "/letters/stats"),
                    antMatcher(GET, "/users/*/letters"),
                    antMatcher(POST, "/users/*/letters"),
                    antMatcher(GET, "/organizers"),
                    antMatcher(GET, "/organizers/*"),
                    antMatcher(PUT, "/organizers"),
                    antMatcher(POST, "/organizers/*/picture/raw"),
                    antMatcher(PUT, "/students/*/courses"),
                    antMatcher(GET, "/retake_exam_sessions"),
                    antMatcher(PUT, "/retake_exam_sessions"),
                    antMatcher(GET, "/retake_exam_sessions/*"),
                    antMatcher(GET, "/retake_exams"),
                    antMatcher(PATCH, "/retake_exams/to_cancel"),
                    antMatcher(PATCH, "/retake_exams/cancel"),
                    antMatcher(PATCH, "/retake_exams/reject"),
                    antMatcher(PATCH, "/retake_exams/status"),
                    antMatcher(PUT, "/retake_exam_sessions/*/retake_exams"),
                    antMatcher(GET, "/students/*/sessions/*/retake_exams"),
                    antMatcher(GET, "/retake_exam_sessions/*/retake_exam_courses"),
                    antMatcher(GET, "/retake_exam_sessions/*/retake_exam_courses/*/participants"),
                    antMatcher(GET, "/retake_exam_sessions/*/retake_exam_participants/export"),
                    antMatcher(
                        GET,
                        "/retake_exam_sessions/*/retake_exam_courses/*/retake_exam_participants/export"),
                    antMatcher(GET, "/global_search/user"),
                    antMatcher(PUT, "/fees/advanced-stats"),
                    nonAccessibleBySuspendedUserPath)),
            AnonymousAuthenticationFilter.class)
        .addFilterAfter(
            new SuspendedStudentFilter(
                new OrRequestMatcher(
                    antMatcher(GET, "/school/files"),
                    antMatcher(GET, "/school/files/*"),
                    antMatcher(GET, "/school/files"),
                    antMatcher(GET, "/school/files/*"),
                    antMatcher(GET, "/students/*/work_files"),
                    antMatcher(GET, "/students/*/work_files/*"),
                    antMatcher(GET, "/users/*/files"),
                    antMatcher(GET, "/users/*/files/*"),
                    antMatcher(GET, "/students/*/scholarship_certificate/raw"),
                    antMatcher(GET, "/students/*/courses/*/grades"),
                    antMatcher(GET, "/announcements"),
                    antMatcher(GET, "/announcements/*"),
                    nonAccessibleBySuspendedUserPath)),
            BearerAuthFilter.class)
        // authorize
        .authorizeHttpRequests(
            request ->
                request
                    .requestMatchers(
                        new OrRequestMatcher(
                            new AntPathRequestMatcher("/ping", GET.name()),
                            new AntPathRequestMatcher("/events", GET.name()),
                            new AntPathRequestMatcher("/hello-world", GET.name()),
                            new AntPathRequestMatcher("/uuid-created", GET.name()),
                            new AntPathRequestMatcher("/health/db", GET.name()),
                            new AntPathRequestMatcher("/health/email", GET.name()),
                            new AntPathRequestMatcher("/health/event1", GET.name()),
                            new AntPathRequestMatcher("/health/event2", GET.name()),
                            new AntPathRequestMatcher("/health/event/uuids", POST.name()),
                            new AntPathRequestMatcher("/health/bucket", GET.name()),
                            // casdoor
                            new AntPathRequestMatcher("/authentication/signin", POST.name()),
                            new AntPathRequestMatcher("/authentication/login-url", GET.name()),
                            new AntPathRequestMatcher("/documenso/webhook", POST.name()),
                            PUBLIC_BADGE,
                            new AntPathRequestMatcher("/**", OPTIONS.toString())))
                    .permitAll()
                    .requestMatchers(GET, "/whoami")
                    .authenticated()
                    //
                    .requestMatchers(new SelfMatcher(GET, "/admins/*", "admins"))
                    .hasAnyRole(ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(PUT, "/admins/*", "admins"))
                    .hasAnyRole(ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(POST, "/admins/*/picture/raw", "admins"))
                    .hasAnyRole(ADMIN.getRole())
                    //
                    // Announcements resources
                    //
                    .requestMatchers(GET, "/teachers/announcements")
                    .hasAnyRole(TEACHER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/teachers/announcements/*")
                    .hasAnyRole(TEACHER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/announcements")
                    .hasAnyRole(STUDENT.getRole(), MONITOR.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/announcements/*")
                    .hasAnyRole(STUDENT.getRole(), MONITOR.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/announcements")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/announcements/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/announcements/*/reaction")
                    .authenticated()
                    .requestMatchers(POST, "/announcements")
                    .hasAnyRole(MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole())
                    //
                    // Student files resources
                    //
                    .requestMatchers(POST, "/school/files/raw")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/school/files")
                    .hasAnyRole(
                        MANAGER.getRole(),
                        TEACHER.getRole(),
                        STUDENT.getRole(),
                        MONITOR.getRole(),
                        ADMIN.getRole(),
                        STAFF_MEMBER.getRole())
                    .requestMatchers(GET, "/school/files/*")
                    .hasAnyRole(
                        MANAGER.getRole(),
                        STUDENT.getRole(),
                        TEACHER.getRole(),
                        MONITOR.getRole(),
                        ADMIN.getRole(),
                        STAFF_MEMBER.getRole())
                    .requestMatchers(GET, "/school/files/share_link")
                    .hasAnyRole(
                        MANAGER.getRole(),
                        STUDENT.getRole(),
                        TEACHER.getRole(),
                        ADMIN.getRole(),
                        STAFF_MEMBER.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*/work_files", "students"))
                    .hasAnyRole(STUDENT.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET, "/students/*/work_files", "students", monitoringStudentService))
                    .hasAnyRole(MONITOR.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*/work_files/*", "students"))
                    .hasAnyRole(STUDENT.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/students/*/group_flows")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/*/group_flows")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), MONITOR.getRole())
                    .requestMatchers(PUT, "/group_flows/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/*/work_files")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/*/work_files/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET, "/students/*/work_files/*", "students", monitoringStudentService))
                    .hasRole(MONITOR.getRole())
                    .requestMatchers(POST, "/students/*/work_files/raw")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/users/*/files/raw")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/users/*/files", "users"))
                    .hasAnyRole(
                        STUDENT.getRole(),
                        TEACHER.getRole(),
                        ADMIN.getRole(),
                        STAFF_MEMBER.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/users/*/files/*", "users"))
                    .hasAnyRole(
                        STUDENT.getRole(),
                        TEACHER.getRole(),
                        ADMIN.getRole(),
                        STAFF_MEMBER.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET, "/users/*/files", "users", monitoringStudentService))
                    .hasRole(MONITOR.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET, "/users/*/files/*", "users", monitoringStudentService))
                    .hasRole(MONITOR.getRole())
                    .requestMatchers(GET, "/users/*/files")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/users/*/files/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/students/*/picture/raw")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(POST, "/teachers/*/picture/raw", "teachers"))
                    .hasRole(TEACHER.getRole())
                    .requestMatchers(POST, "/teachers/*/picture/raw")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(POST, "/managers/*/picture/raw", "managers"))
                    .hasRole(MANAGER.getRole())
                    .requestMatchers(new SelfMatcher(POST, "/admins/*/picture/raw", "admins"))
                    .hasRole(ADMIN.getRole())
                    .requestMatchers(
                        new SelfMatcher(POST, "/staff_members/*/picture/raw", "staff_members"))
                    .hasRole(STAFF_MEMBER.getRole())
                    .requestMatchers(POST, "/staff_members/*/picture/raw")
                    .hasRole(ADMIN.getRole())
                    // STUDENTS
                    .requestMatchers(GET, "/students/import/template")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/students/import")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students")
                    .hasAnyRole(
                        TEACHER.getRole(), MANAGER.getRole(), MONITOR.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*/status-checks", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/students/*/status-checks")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), TEACHER.getRole())
                    .requestMatchers(POST, "/students/*/status-check")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), TEACHER.getRole())
                    .requestMatchers(PATCH, "/students/*/status-checks/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), TEACHER.getRole())
                    .requestMatchers(GET, "/status-checks")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), TEACHER.getRole())
                    .requestMatchers(GET, "/students/*/retake_exams")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), STUDENT.getRole())
                    // STUDENTS
                    //
                    // MONITORS FOLLOWING STUDENTS
                    .requestMatchers(PUT, "/students")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/monitors/*/students")
                    .hasAnyRole(MANAGER.getRole(), MONITOR.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/monitors/*/students", "monitors"))
                    .hasAnyRole(MONITOR.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/monitors/*/students")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET, "/monitors/*/students/*", "students", monitoringStudentService))
                    .hasAnyRole(MONITOR.getRole())
                    .requestMatchers(GET, "/monitors/*/students/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    //
                    // Fees resources
                    //
                    .requestMatchers(GET, "/feeTemplates")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/feeTemplates")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/feeTemplates/*/content")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/feeTemplates/*/content")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/feeCreationJobs")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/feeCreationJobs")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/feeCreationJobs/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/feeCreationJobs/*/students")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/fees/templates")
                    .hasAnyRole(STUDENT.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/fees/templates/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/fees/templates/*")
                    .hasAnyRole(MANAGER.getRole(), STUDENT.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/fees/payments/receipts/raw")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/fees")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/fees/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/fees")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/fees/raw")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/fees/stats")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/fees/advanced-stats")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/fees/advanced-stats")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/fees/advanced-stats-generate")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/fees/export")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/fees/advanced-stats/export")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/mpbs/verify")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*/fees/*/mpbs", "students"))
                    .hasAnyRole(STUDENT.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET, "/students/*/fees/*/mpbs", "students", monitoringStudentService))
                    .hasRole(MONITOR.getRole())
                    .requestMatchers(new SelfMatcher(PUT, "/students/*/fees/*/mpbs", "students"))
                    .hasRole(STUDENT.getRole())
                    .requestMatchers(GET, "/students/*/fees/*/mpbs")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/students/*/fees/*/mpbs")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new SelfMatcher(GET, "/students/*/fees/*/mpbs/verifications", "students"))
                    .hasRole(STUDENT.getRole())
                    .requestMatchers(GET, "/students/*/fees/*/mpbs/verifications")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*/fees/*", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET, "/students/*/fees/*", "students", monitoringStudentService))
                    .hasRole(MONITOR.getRole())
                    .requestMatchers(DELETE, "/students/*/fees/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PATCH, "/students/*/fees/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PATCH, "/students/*/fees/*/archive-status")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/*/fees/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET, "/students/*/fees", "students", monitoringStudentService))
                    .hasRole(MONITOR.getRole())
                    .requestMatchers(
                        new SelfMatcher(GET, "/students/*/fees/*/payments", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET,
                            "/students/*/fees/*/payments",
                            "students",
                            monitoringStudentService))
                    .hasRole(MONITOR.getRole())
                    .requestMatchers(DELETE, "/students/*/fees/*/payments/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new SelfMatcher(
                            GET, "/students/*/fees/*/payments/*/receipt/raw", "students"))
                    .hasRole(STUDENT.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET,
                            "/students/*/fees/*/payments/*/receipt/raw",
                            "students",
                            monitoringStudentService))
                    .hasRole(MONITOR.getRole())
                    .requestMatchers(GET, "/students/*/fees/*/payments/*/receipt/raw")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*/fees/*", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/students/*/fees/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*/fees", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(
                        new SelfMatcher(GET, "/students/*/fees/*/payments", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*/fees/*/mpbs", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/students/*/fees/*/mpbs")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/students/*/fees/*/mpbs", "students")
                    .hasRole(MANAGER.getRole())
                    .requestMatchers(new SelfMatcher(PUT, "/students/*/fees/*/mpbs", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(
                        new SelfMatcher(GET, "/students/*/fees/*/mpbs/verifications", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/students/*/fees/*/mpbs_verifications")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/*/fees/*/payments")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/students/*/fees/*/payments")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), STUDENT.getRole())
                    .requestMatchers(GET, "/students/*/fees")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(POST, "/students/*/fees", "students"))
                    .hasRole(STUDENT.getRole())
                    .requestMatchers(POST, "/students/*/fees")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/students/*/fees")
                    //
                    // Payments resources
                    //
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new SelfMatcher(GET, "/students/*/fees/*/payments", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/students/*/fees/*/payments")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/students/*/fees/*/payments")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PATCH, "/students/payments/validate")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PATCH, "/students/payments/reject")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/credit-payments")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/{student_id}/credit")
                    .hasAnyRole(
                        STUDENT.getRole(), MANAGER.getRole(), ADMIN.getRole(), MONITOR.getRole())
                    .requestMatchers(GET, "/students/{student_id}/credit-transactions")
                    .hasAnyRole(
                        STUDENT.getRole(), MANAGER.getRole(), ADMIN.getRole(), MONITOR.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET, "/students/*", "students", monitoringStudentService))
                    .hasAnyRole(MONITOR.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/students/*")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/*/level")
                    .hasAnyRole(
                        TEACHER.getRole(),
                        MANAGER.getRole(),
                        ADMIN.getRole(),
                        STUDENT.getRole(),
                        MONITOR.getRole())
                    // TODO: clarify PUT STUDENTS/** FOR MANAGERS
                    .requestMatchers(PUT, "/students/**")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    //
                    // Grades resources
                    //
                    .requestMatchers(new SelfMatcher(GET, "/students/*/grades", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET,
                            "/students/*/results_summary",
                            "students",
                            monitoringStudentService))
                    .hasAnyRole(MONITOR.getRole())
                    .requestMatchers(GET, "/students/*/results_summary")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/*/results_summary_transcript")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new SelfMatcher(GET, "/students/*/results_summary", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET,
                            "/students/*/yearly_results/*",
                            "students",
                            monitoringStudentService))
                    .hasAnyRole(MONITOR.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET,
                            "/students/*/yearly_results/*/transcript",
                            "students",
                            monitoringStudentService))
                    .hasAnyRole(MONITOR.getRole())
                    .requestMatchers(GET, "/students/*/yearly_results/*/transcript")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/*/yearly_results/*")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new SelfMatcher(GET, "/students/*/yearly_results/*", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/students/*/grades")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/teachers")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/teachers/*", "teachers"))
                    .hasAnyRole(TEACHER.getRole())
                    .requestMatchers(GET, "/monitors/link")
                    .hasAnyRole(MONITOR.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/monitors/link")
                    .hasAnyRole(MONITOR.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/monitors/*", "monitors"))
                    .hasRole(MONITOR.getRole())
                    .requestMatchers(GET, "/monitors/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/monitors/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new SelfMatcher(GET, "/students/*/fees/*/payments", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/students/*/fees/*/payments")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/students/*/fees/*/payments")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/students/*")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET,
                            "/students/*/courses/*/grades",
                            "students",
                            monitoringStudentService))
                    .hasRole(MONITOR.getRole())
                    .requestMatchers(GET, "/students/*/courses/*/grades")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/badges/raw")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/*/badge")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    // badges, from the public id of their QR code
                    .requestMatchers(GET, "/badges/*/student")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/badges/*/attendance")
                    .hasRole(TEACHER.getRole())
                    .requestMatchers(PUT, "/badges/*/revocation")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/badges/*/events/*/attendance")
                    .hasRole(TEACHER.getRole())
                    // scholarship security conf
                    .requestMatchers(
                        new NonAlumniSelfMatcher(
                            GET, "/students/*/scholarship_certificate/raw", "students"))
                    .hasRole(STUDENT.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET,
                            "/students/*/scholarship_certificate/raw",
                            "students",
                            monitoringStudentService))
                    .hasRole(MONITOR.getRole())
                    .requestMatchers(GET, "/students/*/scholarship_certificate/raw")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/students/**")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*/grades", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/students/*/grades")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET, "/exams/*/students/*/grade", "students", monitoringStudentService))
                    .hasAnyRole(MONITOR.getRole())
                    .requestMatchers(GET, "/exams/*/students/*/grade")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/exams/*/students/*/grade")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/exams/*/students/*/grade/update")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/grades/*/history")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/fees")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/teachers")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/teachers/*", "teachers"))
                    .hasAnyRole(TEACHER.getRole())
                    .requestMatchers(GET, "/teachers/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(PUT, "/teachers/*", "teachers"))
                    .hasRole(TEACHER.getRole())
                    .requestMatchers(PUT, "/teachers/**")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(PUT, "/managers/*", "managers"))
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/monitors")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/monitors")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers("/managers/**")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/groups")
                    .authenticated()
                    .requestMatchers(GET, "/groups/*")
                    .authenticated()
                    .requestMatchers(GET, "/groups/*/course_assignments")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/groups/*/course_assignments/*")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/groups/*/course_assignments")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/teachers/*/course_assignments")
                    .hasAnyRole(
                        STUDENT.getRole(), TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/teachers/*/course_assignments")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new CourseAssignmentTeacherMatcher(
                            PUT,
                            "/groups/*/course_assignments/*/exams",
                            "course_assignments",
                            courseAssignmentService))
                    .hasAnyRole(TEACHER.getRole())
                    .requestMatchers(GET, "/groups/*/course_assignments/*/exams")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/course_assignments/*/exams/*")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/groups/*/course_assignments/*/exams/*/grades")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new SelfMatcher(
                            GET,
                            "/groups/*/course_assignments/*/exams/*/students/*/grade",
                            "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/groups/*/course_assignments/*/exams/*/students/*/grade")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/course_assignments")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/course_assignments")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/course_assignments/*/exams")
                    .authenticated()
                    .requestMatchers(PUT, "/course_assignments/*/exams")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/exams")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/exams/*")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/exams/*/grades")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/exams/*/grades")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/exams/*/grades/import")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/exams/*/grades/import/template")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/exams/*/grades/import/update")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/exams/*/grades/update")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/exams/*/grade/stats")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/event_participants")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/exams")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/retake_exam_sessions")
                    .hasAnyRole(
                        TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole(), STUDENT.getRole())
                    .requestMatchers(GET, "/retake_exam_sessions/*")
                    .hasAnyRole(
                        TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole(), STUDENT.getRole())
                    .requestMatchers(PUT, "/retake_exam_sessions")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/retake_exams")
                    .hasAnyRole(
                        TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole(), STUDENT.getRole())
                    .requestMatchers(PATCH, "/retake_exams/to_cancel")
                    .hasAnyRole(
                        TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole(), STUDENT.getRole())
                    .requestMatchers(PATCH, "/retake_exams/cancel")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PATCH, "/retake_exams/reject")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PATCH, "/retake_exams/status")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/retake_exam_sessions/*/retake_exams")
                    .hasAnyRole(
                        MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole(), STUDENT.getRole())
                    .requestMatchers(GET, "/students/*/sessions/*/retake_exams")
                    .hasAnyRole(
                        MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole(), STUDENT.getRole())
                    .requestMatchers(GET, "/retake_exam_sessions/*/retake_exam_courses")
                    .hasAnyRole(
                        MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole(), STUDENT.getRole())
                    .requestMatchers(
                        GET, "/retake_exam_sessions/*/retake_exam_courses/*/participants")
                    .hasAnyRole(MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/retake_exam_sessions/*/retake_exam_participants/export")
                    .hasAnyRole(MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        GET,
                        "/retake_exam_sessions/*/retake_exam_courses/*/retake_exam_participants/export")
                    .hasAnyRole(MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new CourseAssignmentTeacherMatcher(
                            PUT,
                            "/groups/*/course_assignments/*/exams",
                            "course_assignments",
                            courseAssignmentService))
                    .hasAnyRole(TEACHER.getRole())
                    .requestMatchers(GET, "/groups/*/course_assignments/*/exams")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/groups/*/course_assignments/*/exams/*/grades")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new SelfMatcher(
                            GET,
                            "/groups/*/course_assignments/*/exams/*/students/*/grade",
                            "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/groups/*/course_assignments/*/exams/*/students/*/grade")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/groups/*/students")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/groups/*/students/raw", ADMIN.getRole())
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/groups/**")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/groups/**")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/courses")
                    .authenticated()
                    .requestMatchers(PUT, "/courses")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/courses/**")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/courses/*")
                    .authenticated()
                    .requestMatchers(GET, "/courses/*/exams")
                    .authenticated()
                    .requestMatchers(GET, "/courses/*/exams/*")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/courses/*/exams/*/details")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new SelfMatcher(GET, "/courses/*/exams/*/participants/*", "participants"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/courses/*/exams/*/participants/*")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*/courses", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    //
                    // Comments resources
                    //
                    .requestMatchers(GET, "/comments")
                    .hasAnyRole(MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*/comments", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET, "/students/*/comments", "students", monitoringStudentService))
                    .hasRole(MONITOR.getRole())
                    .requestMatchers(GET, "/students/*/comments")
                    .hasAnyRole(MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/students/*/comments")
                    .hasAnyRole(MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/result_overviews")
                    .hasAnyRole(MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/result_overviews/raw/xlsx")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/promotions/*/yearly_results/raw/xlsx")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    //
                    // Staff resources
                    //
                    .requestMatchers(GET, "/staff_members")
                    .hasAnyRole(ADMIN.getRole())
                    .requestMatchers(PUT, "/staff_members")
                    .hasAnyRole(ADMIN.getRole())
                    .requestMatchers(GET, "/staff_members/raw/xlsx")
                    .hasAnyRole(ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/staff_members/*", "staff_members"))
                    .hasAnyRole(STAFF_MEMBER.getRole())
                    .requestMatchers(GET, "/staff_members/*")
                    .hasAnyRole(ADMIN.getRole())
                    .requestMatchers(PUT, "/staff_members/*")
                    .hasAnyRole(ADMIN.getRole(), STAFF_MEMBER.getRole())
                    //
                    // Organizer resources
                    //
                    .requestMatchers(GET, "/organizers")
                    .hasAnyRole(ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/organizers/*", "organizers"))
                    .hasAnyRole(ORGANIZER.getRole())
                    .requestMatchers(GET, "/organizers/*")
                    .hasAnyRole(ADMIN.getRole())
                    .requestMatchers(PUT, "/organizers")
                    .hasAnyRole(ADMIN.getRole())
                    .requestMatchers(
                        new SelfMatcher(POST, "/organizers/*/picture/raw", "organizers"))
                    .hasRole(ORGANIZER.getRole())
                    //
                    // Letter resources
                    //
                    .requestMatchers(GET, "/students/letters")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/letters")
                    .hasAnyRole(ADMIN.getRole())
                    .requestMatchers(GET, "/letters/stats")
                    .hasAnyRole(ADMIN.getRole())
                    .requestMatchers(GET, "/students/letters/stats")
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(PUT, "/letters")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/letters/*")
                    .hasAnyRole(MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(POST, "/users/*/letters", "users"))
                    .hasAnyRole(
                        STUDENT.getRole(),
                        TEACHER.getRole(),
                        ADMIN.getRole(),
                        STAFF_MEMBER.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/users/*/letters", "users"))
                    .hasAnyRole(
                        STUDENT.getRole(),
                        TEACHER.getRole(),
                        ADMIN.getRole(),
                        STAFF_MEMBER.getRole(),
                        MONITOR.getRole())
                    .requestMatchers(GET, "/users/*/letters")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), MONITOR.getRole())
                    .requestMatchers(POST, "/users/*/letters")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), MONITOR.getRole())
                    //
                    // Event resources
                    //
                    .requestMatchers(GET, "/events/students/*/stats")
                    .hasAnyRole(
                        TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(GET, "/events/stats")
                    .hasAnyRole(
                        MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(PUT, "/events")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(GET, "/events/*")
                    .hasAnyRole(
                        ORGANIZER.getRole(),
                        MANAGER.getRole(),
                        TEACHER.getRole(),
                        STUDENT.getRole(),
                        ADMIN.getRole())
                    .requestMatchers(DELETE, "/events/*")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(GET, "/events/*/participants")
                    .hasAnyRole(
                        MANAGER.getRole(),
                        TEACHER.getRole(),
                        STUDENT.getRole(),
                        ADMIN.getRole(),
                        ORGANIZER.getRole())
                    .requestMatchers(PUT, "/events/*/participants")
                    .hasAnyRole(MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/events/*/stats")
                    .hasAnyRole(
                        MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    //
                    // Timetable resources
                    //
                    .requestMatchers(GET, TIMETABLE_TEMPLATE_PATH)
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(GET, TIMETABLE_IMPORTS_PATH)
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(POST, TIMETABLE_IMPORTS_PATH)
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(GET, TIMETABLE_IMPORT_FILE_PATH)
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(POST, TIMETABLE_IMPORT_PUBLICATION_PATH)
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(GET, TIMETABLE_IMPORT_BY_ID_PATH)
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(GET, TIMETABLE_VERSIONS_PATH)
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(GET, TIMETABLE_VERSION_CHANGES_PATH)
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(GET, TIMETABLE_VERSION_BY_ID_PATH)
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(GET, TIMETABLE_ROLLBACK_PREVIEW_PATH)
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(POST, TIMETABLE_ROLLBACKS_PATH)
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(GET, "/promotions")
                    .hasAnyRole(
                        MANAGER.getRole(), TEACHER.getRole(), STUDENT.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/promotions")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers("/promotions/*")
                    .hasAnyRole(
                        MANAGER.getRole(), TEACHER.getRole(), STUDENT.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/promotions/*/students")
                    .hasAnyRole(MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/promotions/*/groups")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/cors")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new StudentCorMatcher(GET, "/cors/*", "cors", corRepository))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/cors/*")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, "/cors/*/comment")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*/cors", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/students/*/cors")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/students/*/cors")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(POST, COMPLAINTS_PATH)
                    .hasAnyRole(STUDENT.getRole(), MONITOR.getRole())
                    .requestMatchers(GET, COMPLAINTS_PATH)
                    .hasAnyRole(
                        ADMIN.getRole(),
                        MANAGER.getRole(),
                        STAFF_MEMBER.getRole(),
                        TEACHER.getRole())
                    .requestMatchers(
                        new StudentComplaintMatcher(
                            GET,
                            COMPLAINTS_BY_ID_PATH,
                            COMPLAINTS_STRING_BEFORE_ID,
                            complaintRepository))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(
                        new AssigneeComplaintMatcher(
                            GET,
                            COMPLAINTS_BY_ID_PATH,
                            COMPLAINTS_STRING_BEFORE_ID,
                            complaintAssigneeRepository))
                    .hasAnyRole(TEACHER.getRole())
                    .requestMatchers(
                        new MonitorComplaintMatcher(
                            GET,
                            COMPLAINTS_BY_ID_PATH,
                            COMPLAINTS_STRING_BEFORE_ID,
                            complaintRepository,
                            monitoringStudentService))
                    .hasAnyRole(MONITOR.getRole())
                    .requestMatchers(GET, COMPLAINTS_BY_ID_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole(), STAFF_MEMBER.getRole())
                    .requestMatchers(PUT, "/complaints/*/assignees")
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(
                        new AssigneeComplaintMatcher(
                            PUT,
                            COMPLAINTS_STATUS_PATH,
                            COMPLAINTS_STRING_BEFORE_ID,
                            complaintAssigneeRepository))
                    .hasAnyRole(TEACHER.getRole())
                    .requestMatchers(PUT, COMPLAINTS_STATUS_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole(), STAFF_MEMBER.getRole())
                    .requestMatchers(
                        new StudentComplaintMatcher(
                            GET,
                            COMPLAINTS_HISTORY_PATH,
                            COMPLAINTS_STRING_BEFORE_ID,
                            complaintRepository))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(
                        new AssigneeComplaintMatcher(
                            GET,
                            COMPLAINTS_HISTORY_PATH,
                            COMPLAINTS_STRING_BEFORE_ID,
                            complaintAssigneeRepository))
                    .hasAnyRole(TEACHER.getRole())
                    .requestMatchers(
                        new MonitorComplaintMatcher(
                            GET,
                            COMPLAINTS_HISTORY_PATH,
                            COMPLAINTS_STRING_BEFORE_ID,
                            complaintRepository,
                            monitoringStudentService))
                    .hasAnyRole(MONITOR.getRole())
                    .requestMatchers(GET, COMPLAINTS_HISTORY_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole(), STAFF_MEMBER.getRole())
                    .requestMatchers(
                        new StudentComplaintMatcher(
                            GET,
                            COMPLAINTS_ATTACHMENTS_PATH,
                            COMPLAINTS_STRING_BEFORE_ID,
                            complaintRepository))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(
                        new AssigneeComplaintMatcher(
                            GET,
                            COMPLAINTS_ATTACHMENTS_PATH,
                            COMPLAINTS_STRING_BEFORE_ID,
                            complaintAssigneeRepository))
                    .hasAnyRole(TEACHER.getRole())
                    .requestMatchers(
                        new MonitorComplaintMatcher(
                            GET,
                            COMPLAINTS_ATTACHMENTS_PATH,
                            COMPLAINTS_STRING_BEFORE_ID,
                            complaintRepository,
                            monitoringStudentService))
                    .hasAnyRole(MONITOR.getRole())
                    .requestMatchers(GET, COMPLAINTS_ATTACHMENTS_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole(), STAFF_MEMBER.getRole())
                    .requestMatchers(
                        new StudentComplaintMatcher(
                            POST,
                            COMPLAINTS_ATTACHMENTS_RAW_PATH,
                            COMPLAINTS_STRING_BEFORE_ID,
                            complaintRepository))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(
                        new AssigneeComplaintMatcher(
                            POST,
                            COMPLAINTS_ATTACHMENTS_RAW_PATH,
                            COMPLAINTS_STRING_BEFORE_ID,
                            complaintAssigneeRepository))
                    .hasAnyRole(TEACHER.getRole())
                    .requestMatchers(
                        new MonitorComplaintMatcher(
                            POST,
                            COMPLAINTS_ATTACHMENTS_RAW_PATH,
                            COMPLAINTS_STRING_BEFORE_ID,
                            complaintRepository,
                            monitoringStudentService))
                    .hasAnyRole(MONITOR.getRole())
                    .requestMatchers(POST, COMPLAINTS_ATTACHMENTS_RAW_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole(), STAFF_MEMBER.getRole())
                    .requestMatchers(new SelfMatcher(GET, STUDENTS_COMPLAINTS_PATH, "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(
                        new StudentMonitorMatcher(
                            GET, STUDENTS_COMPLAINTS_PATH, "students", monitoringStudentService))
                    .hasAnyRole(MONITOR.getRole())
                    .requestMatchers(GET, STUDENTS_COMPLAINTS_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole(), STAFF_MEMBER.getRole())
                    .requestMatchers(GET, COMPLAINT_ROUTINGS_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(POST, COMPLAINT_ROUTINGS_PATH)
                    .hasAnyRole(ADMIN.getRole())
                    .requestMatchers(GET, "/complaint-routings/last")
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole(), STAFF_MEMBER.getRole())
                    .requestMatchers(POST, "/documenso-templates/sync")
                    .hasAnyRole(ADMIN.getRole())
                    .requestMatchers(GET, "/documenso-templates")
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(POST, "/documenso-documents")
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(POST, "/promotions/*/documenso-documents")
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(GET, "/promotions/*/documenso-documents")
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(
                        new SelfMatcher(GET, "/monitors/*/documenso-documents", "monitors"))
                    .hasAnyRole(MONITOR.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/monitors/*/documenso-documents")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/documenso-documents/*/signing-token")
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole(), MONITOR.getRole())
                    .requestMatchers(GET, "/documenso-documents/*/file-url")
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole(), MONITOR.getRole())
                    .requestMatchers(GET, "/sms-contacts")
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(GET, SMS_CONTACTS_BY_ID_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(DELETE, SMS_CONTACTS_BY_ID_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(POST, "/sms-contacts/*/messages")
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(GET, SMS_CONTACT_GROUPS_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(POST, SMS_CONTACT_GROUPS_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(GET, SMS_CONTACT_GROUPS_BY_ID_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(PUT, SMS_CONTACT_GROUPS_BY_ID_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(DELETE, SMS_CONTACT_GROUPS_BY_ID_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(POST, SMS_CONTACT_GROUP_MEMBER_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(DELETE, SMS_CONTACT_GROUP_MEMBER_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(GET, "/sms-balance")
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(POST, SMS_CAMPAIGNS_BY_CONTACTS_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(POST, SMS_CAMPAIGNS_BY_MANUAL_NUMBERS_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(POST, SMS_CAMPAIGNS_BY_GROUPS_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(POST, SMS_CAMPAIGNS_BY_FILE_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(GET, SMS_CAMPAIGNS_PATH)
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(GET, "/sms-campaigns/*")
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(GET, "/sms-campaigns/*/logs")
                    .hasAnyRole(ADMIN.getRole(), MANAGER.getRole())
                    .requestMatchers(GET, "/attendance")
                    .hasAnyRole(MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/event/*/students/raw/xlsx")
                    .hasAnyRole(
                        MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole(), ORGANIZER.getRole())
                    .requestMatchers(GET, "/promotion/*/students/raw/xlsx")
                    .hasAnyRole(MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/raw/xlsx")
                    .hasAnyRole(MANAGER.getRole(), TEACHER.getRole(), ADMIN.getRole())
                    // .requestMatchers(new SelfMatcher(GET, "/attendance", "students"))
                    // .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(POST, "/attendance/movement")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*/courses", "students"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/courses/*")
                    .authenticated()
                    .requestMatchers(GET, "/courses/*/course_assignments")
                    .authenticated()
                    .requestMatchers(GET, "/courses/*/exams")
                    .authenticated()
                    .requestMatchers(GET, "/students/*/attendance")
                    .authenticated()
                    .requestMatchers(GET, "/courses/*/exams/*")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/courses/*" + "/exams/*/details")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new SelfMatcher(
                            GET, "/courses/*" + "/exams/*/participants/*", "participants"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/courses/*" + "/exams/*/participants/*")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(
                        new SelfMatcher(GET, "/courses/*/student/*/exams/grades", "student"))
                    .hasAnyRole(STUDENT.getRole())
                    .requestMatchers(GET, "/courses/*/student/*/exams/grades")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(new SelfMatcher(GET, "/students/*/courses", "students"))
                    .hasAnyRole(STUDENT.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/students/*/courses")
                    .hasAnyRole(TEACHER.getRole(), MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(PUT, "/students/*/courses")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(GET, "/global_search/user")
                    .hasAnyRole(MANAGER.getRole(), ADMIN.getRole())
                    .requestMatchers(nonAccessibleBySuspendedUserPath)
                    .authenticated()
                    .requestMatchers("/**")
                    .denyAll())
        .cors(Customizer.withDefaults())
        // disable superfluous protections
        // Eg if all clients are non-browser then no csrf
        // https://docs.spring.io/spring-security/site/docs/3.2.0.CI-SNAPSHOT/reference/html/csrf.html,
        // Sec 13.3
        .csrf(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable);
    // formatter:on
    return httpSecurity.build();
  }

  private Exception forbiddenWithRemoteInfo(HttpServletRequest req) {
    log.info(
        String.format(
            "Access is denied for remote caller: address=%s, host=%s, port=%s",
            req.getRemoteAddr(), req.getRemoteHost(), req.getRemotePort()));
    return new ForbiddenException("Access is denied");
  }

  private BearerAuthFilter bearerFilter(RequestMatcher requiresAuthenticationRequestMatcher) {
    BearerAuthFilter bearerFilter =
        new BearerAuthFilter(requiresAuthenticationRequestMatcher, AUTHORIZATION_HEADER);
    bearerFilter.setAuthenticationManager(authenticationManager());
    bearerFilter.setAuthenticationSuccessHandler(
        (httpServletRequest, httpServletResponse, authentication) -> {});
    bearerFilter.setAuthenticationFailureHandler(
        (req, res, e) ->
            // note(spring-exception)
            // issues like when a user is not found(i.e. UsernameNotFoundException)
            // or other exceptions thrown inside authentication provider.
            // In fact, this handles other authentication exceptions that are
            // not handled by AccessDeniedException and AuthenticationEntryPoint
            exceptionResolver.resolveException(req, res, null, forbiddenWithRemoteInfo(req)));
    return bearerFilter;
  }
}
