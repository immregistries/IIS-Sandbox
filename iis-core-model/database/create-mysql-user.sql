-- ${ENV_IIS_MYSQL_PASSWORD} is a placeholder: replace it with the password for 'iis_web' before running this script.
CREATE USER
   'iis_web' IDENTIFIED WITH mysql_native_password
                                    BY '${ENV_IIS_MYSQL_PASSWORD}';
GRANT ALL ON iis_alongside_jpa.* TO 'iis_web';