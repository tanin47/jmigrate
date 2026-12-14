# --- !Ups

CREATE TABLE `jmigrate_multi_first` (id INT);
CREATE TABLE `jmigrate_multi_second` (id INT);

# --- !Downs

DROP TABLE `jmigrate_multi_second`;
DROP TABLE `jmigrate_multi_first`;
