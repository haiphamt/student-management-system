INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM app_role r
JOIN permission p ON p.code = 'CONFIG_WRITE'
WHERE r.code = 'ACADEMIC_STAFF'
  AND NOT EXISTS (
    SELECT 1 FROM role_permission existing
    WHERE existing.role_id = r.id AND existing.permission_id = p.id
  );
