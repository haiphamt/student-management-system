INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM app_role r
JOIN permission p ON p.code = 'REPORT_VIEW'
LEFT JOIN role_permission rp ON rp.role_id = r.id AND rp.permission_id = p.id
WHERE r.code = 'SCHOOL_LEADERSHIP' AND rp.role_id IS NULL;
