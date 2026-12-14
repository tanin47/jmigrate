# --- !Ups

INSERT INTO "jmigrate_multi_first" (id) VALUES (1);
INSERT INTO "jmigrate_multi_first" (id) VALUES (2);

# --- !Downs

DELETE FROM "jmigrate_multi_second";
DELETE FROM "jmigrate_multi_first";
