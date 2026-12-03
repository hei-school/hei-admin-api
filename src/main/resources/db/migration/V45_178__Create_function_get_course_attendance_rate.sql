CREATE OR REPLACE FUNCTION public.get_course_attendance_rate(
    p_course_code    varchar,        -- e.g. 'PROG3'
    p_from_date      date,           -- inclusive, NULL = no lower bound
    p_to_date        date,           -- inclusive, NULL = no upper bound
    p_academic_year  varchar         -- e.g. '2025-2026' (Nov 1st -> Oct 31st)
)
    RETURNS TABLE
            (
                user_id             varchar,
                reference           varchar,
                first_name          varchar,
                group_ref           varchar,
                current_sessions    bigint,
                present             bigint,
                late                bigint,
                absent              bigint,
                attendance_rate     numeric
            )
    LANGUAGE plpgsql
    STABLE
AS
$function$
#variable_conflict use_column
DECLARE
    v_tz          constant text := 'Indian/Antananarivo';
    v_start_year  int;
    v_end_year    int;
    v_window_from timestamptz;
    v_window_to   timestamptz;   -- exclusive
BEGIN
    -- academic year: 'YYYY-YYYY' with consecutive years
    IF p_academic_year IS NULL OR p_academic_year !~ '^\s*\d{4}\s*-\s*\d{4}\s*$' THEN
        RAISE EXCEPTION 'Invalid academic year "%": expected format YYYY-YYYY (e.g. 2025-2026)', p_academic_year;
    END IF;
    v_start_year := substring(p_academic_year FROM '(\d{4})\s*-')::int;
    v_end_year   := substring(p_academic_year FROM '-\s*(\d{4})')::int;
    IF v_end_year <> v_start_year + 1 THEN
        RAISE EXCEPTION 'Invalid academic year "%": years must be consecutive', p_academic_year;
    END IF;

    -- window = academic year ∩ [p_from_date, p_to_date]
    v_window_from := make_timestamp(v_start_year, 11, 1, 0, 0, 0) AT TIME ZONE v_tz;
    v_window_to   := make_timestamp(v_end_year, 11, 1, 0, 0, 0) AT TIME ZONE v_tz;
    IF p_from_date IS NOT NULL THEN
        v_window_from := GREATEST(v_window_from, p_from_date::timestamp AT TIME ZONE v_tz);
    END IF;
    IF p_to_date IS NOT NULL THEN
        v_window_to := LEAST(v_window_to, (p_to_date + 1)::timestamp AT TIME ZONE v_tz);
    END IF;

    RETURN QUERY
        WITH current_members AS (
            -- student's current group (same rule as the app: JOIN > LEAVE)
            SELECT gf.group_id, gf.student_id
            FROM group_flow gf
            GROUP BY gf.group_id, gf.student_id
            HAVING SUM(CASE WHEN gf.group_flow_type = 'JOIN'  THEN 1 ELSE 0 END)
                 > SUM(CASE WHEN gf.group_flow_type = 'LEAVE' THEN 1 ELSE 0 END)
        ),
        course_events AS (
            SELECT e.id
            FROM "event" e
                     JOIN course c ON c.id = e.course_id AND c.code = p_course_code
            WHERE e.type = 'COURSE'
              AND e.is_deleted IS NOT TRUE
              AND e.begin_datetime >= v_window_from
              AND e.begin_datetime <  v_window_to
              AND e.end_datetime   <= now()
        ),
        called_events AS (
            -- session "called" for a group = at least one participant of the group already checked
            SELECT ep.event_id, ep.group_id
            FROM event_participant ep
                     JOIN course_events ce ON ce.id = ep.event_id
            WHERE ep.status <> 'UNCHECKED'
            GROUP BY ep.event_id, ep.group_id
        )
        SELECT u.id::varchar,
               u.ref::varchar,
               u.first_name::varchar,
               g.ref::varchar,
               COUNT(*),
               COUNT(*) FILTER (WHERE ep.status = 'PRESENT'),
               COUNT(*) FILTER (WHERE ep.status = 'LATE'),
               COUNT(*) FILTER (WHERE ep.status IN ('MISSING', 'UNCHECKED')),
               ROUND(100.0 * COUNT(*) FILTER (WHERE ep.status IN ('PRESENT', 'LATE'))
                         / COUNT(*), 2)
        FROM event_participant ep
                 JOIN called_events ce ON ce.event_id = ep.event_id AND ce.group_id = ep.group_id
                 JOIN current_members cm ON cm.group_id = ep.group_id AND cm.student_id = ep.participant_id
                 JOIN "group" g ON g.id = ep.group_id
                 JOIN "user" u ON u.id = ep.participant_id
                              AND u.role = 'STUDENT'
                              AND u.is_deleted IS NOT TRUE
        GROUP BY u.id, u.ref, u.first_name, g.id, g.ref
        ORDER BY g.ref, u.ref;
END;
$function$;
