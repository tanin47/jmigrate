# --- !Ups

CREATE TABLE `jmigrate_partial_first` (id INT);
CREATE TABLE `jmigrate_partial_second` (id NON_EXISTENT_TYPE);

# --- !Downs

DROP TABLE `jmigrate_partial_second`;
DROP TABLE `jmigrate_partial_first`;
