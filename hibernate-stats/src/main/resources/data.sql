INSERT INTO author(id, name) VALUES (1, 'Ursula K. Le Guin');
INSERT INTO author(id, name) VALUES (2, 'Octavia Butler');

INSERT INTO book(id, title, author_id) VALUES (1, 'The Left Hand of Darkness', 1);
INSERT INTO book(id, title, author_id) VALUES (2, 'The Dispossessed', 1);
INSERT INTO book(id, title, author_id) VALUES (3, 'Kindred', 2);
INSERT INTO book(id, title, author_id) VALUES (4, 'Parable of the Sower', 2);

ALTER SEQUENCE author_seq RESTART WITH 101;
ALTER SEQUENCE book_seq RESTART WITH 101;
