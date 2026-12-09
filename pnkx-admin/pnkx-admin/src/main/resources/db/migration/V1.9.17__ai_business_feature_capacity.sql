-- Preserve existing system parameters while allowing independently managed AI domain features.
ALTER TABLE sys_config MODIFY COLUMN config_value LONGTEXT;
