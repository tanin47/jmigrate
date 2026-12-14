# --- !Ups

CREATE TABLE "jmigrate_fail_first" (id INT);
INSERT INTO "jmigrate_fail_non_existent" (id) VALUES (1);

# --- !Downs

DROP TABLE "jmigrate_fail_first";
