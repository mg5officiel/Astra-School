-- Le lien de parenté est propre à l'association élève-responsable,
-- car un même responsable peut avoir des liens différents avec plusieurs enfants.
ALTER TABLE student_guardian ADD COLUMN relationship VARCHAR(60);
UPDATE student_guardian sg
   SET relationship = lg.relationship
  FROM legal_guardian lg
 WHERE lg.id = sg.guardian_id;
ALTER TABLE student_guardian ALTER COLUMN relationship SET NOT NULL;

-- La colonne historique reste temporairement présente pour compatibilité,
-- mais les nouvelles lectures/écritures utilisent student_guardian.relationship.
