# --- !Ups

CREATE TABLE "jmigrate_fail_first" (id INT);
CREATE TABLE "jmigrate_fail_second" (id NON_EXISTENT_TYPE);

# --- !Downs

DROP TABLE "jmigrate_fail_second";
DROP TABLE "jmigrate_fail_first";
