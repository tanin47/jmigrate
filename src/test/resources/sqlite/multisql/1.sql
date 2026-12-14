# --- !Ups

CREATE TABLE "jmigrate_multi_first" (id INT);
CREATE TABLE "jmigrate_multi_second" (id INT);
-- A trigger body contains semicolons as well.
CREATE TRIGGER "jmigrate_multi_trigger" AFTER INSERT ON "jmigrate_multi_first"
BEGIN
    INSERT INTO "jmigrate_multi_second" (id) VALUES (NEW.id);
END;

# --- !Downs

DROP TRIGGER "jmigrate_multi_trigger";
DROP TABLE "jmigrate_multi_second";
DROP TABLE "jmigrate_multi_first";
