INSERT INTO categories (user_id, name, type, color, icon, parent_id, is_default)
SELECT u.id, seed.name, seed.type, seed.color, seed.icon, NULL, seed.is_default
FROM users u
CROSS JOIN (
    SELECT 'Comida' AS name, 'EXPENSE' AS type, '#F97316' AS color, 'utensils' AS icon, FALSE AS is_default
    UNION ALL SELECT 'Transporte', 'EXPENSE', '#3B82F6', 'car', FALSE
    UNION ALL SELECT 'Vivienda', 'EXPENSE', '#8B5CF6', 'home', FALSE
    UNION ALL SELECT 'Salud', 'EXPENSE', '#EF4444', 'heart-pulse', FALSE
    UNION ALL SELECT 'Entretenimiento', 'EXPENSE', '#EC4899', 'film', FALSE
    UNION ALL SELECT 'Otros', 'EXPENSE', '#64748B', 'ellipsis', TRUE
    UNION ALL SELECT 'Salario', 'INCOME', '#10B981', 'briefcase', FALSE
    UNION ALL SELECT 'Otros ingresos', 'INCOME', '#14B8A6', 'wallet', TRUE
) seed
WHERE u.status = 'ACTIVE'
  AND NOT EXISTS (
      SELECT 1
      FROM categories c
      WHERE c.user_id = u.id
  );
