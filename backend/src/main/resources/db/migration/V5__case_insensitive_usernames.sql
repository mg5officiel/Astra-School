-- Éviter les doublons de noms d'utilisateur qui ne diffèrent que par la casse.
CREATE UNIQUE INDEX uq_app_user_username_ci ON app_user (lower(username));
