-- 안전·찌르기·그룹 초대 링크 기능 배포용 수동 SQL (MySQL 8.0)
--
-- 스키마는 ddl-auto: update로 반영되므로 새 테이블과 새 컬럼은 첫 부팅 때 Hibernate가 만든다.
--   새 테이블: member_blocks, quote_reports, group_invite_links
--   새 컬럼:  poke.poke_date (DATE, NULL 허용)
-- 이 파일은 Hibernate가 해 주지 않는 일만 다룬다.
--   (1) 기존 poke 행에 poke_date 채우기
--   (2) 유니크 제약이 실제로 생겼는지 확인하고, 없으면 추가하기
--
-- 실행 순서: 새 버전을 배포해 한 번 부팅시킨 뒤(테이블·컬럼 생성 후) 실행한다.
-- 실행 전에 RDS 스냅샷을 만든다. 각 단계는 다시 실행해도 안전하다.

-- ── 0. 사전 확인 ───────────────────────────────────────────

-- poke_date 컬럼이 생겼는지 확인 (1행이 나와야 함)
SELECT COLUMN_NAME, DATA_TYPE, IS_NULLABLE
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'poke' AND COLUMN_NAME = 'poke_date';

-- ── 1. 기존 찌르기 데이터에 poke_date 채우기 ─────────────────
-- 예전에는 하루 1회 제한이 없어 같은 날 같은 상대에게 여러 번 찌른 행이 있을 수 있다.
-- 유니크 (sender_id, receiver_id, poke_date)와 충돌하지 않도록,
-- (보낸 사람, 받는 사람, 날짜)별 가장 최근 행에만 날짜를 넣고 나머지는 NULL로 둔다.
-- (MySQL 유니크 인덱스는 NULL을 여러 개 허용한다. NULL인 과거 행은 오늘 찌르기 판정에 쓰이지 않는다.)
-- create_date는 서버 TZ=Asia/Seoul로 저장된 값이므로 DATE()가 곧 KST 날짜다.

UPDATE poke p
JOIN (
    SELECT MAX(id) AS id
    FROM poke
    GROUP BY sender_id, receiver_id, DATE(create_date)
) latest ON latest.id = p.id
SET p.poke_date = DATE(p.create_date)
WHERE p.poke_date IS NULL;

-- ── 2. 유니크 제약 확인 ─────────────────────────────────────
-- 새 테이블의 유니크 제약은 테이블을 만들 때 함께 생긴다.
-- 기존 poke 테이블은 ddl update가 제약 추가를 조용히 건너뛸 수 있으니 확인한다.

SELECT TABLE_NAME, CONSTRAINT_NAME
FROM information_schema.TABLE_CONSTRAINTS
WHERE TABLE_SCHEMA = DATABASE()
  AND CONSTRAINT_TYPE = 'UNIQUE'
  AND CONSTRAINT_NAME IN (
      'uk_poke_sender_receiver_date',
      'uk_member_block_blocker_blocked',
      'uk_quote_report_reporter_quote'
  );
-- group_invite_links.token 의 유니크 인덱스도 확인
SHOW INDEX FROM group_invite_links WHERE Column_name = 'token' AND Non_unique = 0;

-- 위 조회에서 uk_poke_sender_receiver_date가 빠져 있으면 실행한다.
-- ALTER TABLE poke
--     ADD CONSTRAINT uk_poke_sender_receiver_date UNIQUE (sender_id, receiver_id, poke_date);

-- 다른 제약이 빠져 있으면 (보통은 해당 없음):
-- ALTER TABLE member_blocks
--     ADD CONSTRAINT uk_member_block_blocker_blocked UNIQUE (blocker_id, blocked_id);
-- ALTER TABLE quote_reports
--     ADD CONSTRAINT uk_quote_report_reporter_quote UNIQUE (reporter_id, quote_id);
-- ALTER TABLE group_invite_links ADD CONSTRAINT uk_group_invite_links_token UNIQUE (token);

-- ── 참고 ───────────────────────────────────────────────────
-- * notification_setting.like_enabled 컬럼은 그대로 둔다 (NOT NULL 기존 컬럼, 앱에서 더 이상 읽지 않음).
-- * 기존 LIKE 알림과 거절 알림 행은 삭제하지 않는다. 목록과 안 읽은 수에서만 제외된다.
