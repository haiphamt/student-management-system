UPDATE semester SET subject_formula = 'WEIGHTED_PER_SCORE' WHERE subject_formula <> 'WEIGHTED_PER_SCORE';
UPDATE global_config SET `value` = 'WEIGHTED_PER_SCORE' WHERE config_key = 'subjectFormula';
