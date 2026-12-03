DELETE rp
FROM role_permission rp
JOIN app_role r ON r.id = rp.role_id
JOIN permission p ON p.id = rp.permission_id
WHERE r.code = 'ADMIN'
  AND p.code NOT IN ('USER_MANAGE', 'ROLE_MANAGE', 'CONFIG_VIEW', 'CONFIG_WRITE');
