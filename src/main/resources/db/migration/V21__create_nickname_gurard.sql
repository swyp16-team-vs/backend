CREATE TABLE nickname_guard (
                                nickname VARCHAR(81) NOT NULL,
                                PRIMARY KEY (nickname)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

INSERT INTO nickname_guard (nickname)
SELECT DISTINCT CONCAT(adjective.word, ' ', animal.word)
FROM nickname_word AS adjective
         CROSS JOIN nickname_word AS animal
WHERE adjective.type = 'ADJECTIVE'
  AND animal.type = 'ANIMAL';
