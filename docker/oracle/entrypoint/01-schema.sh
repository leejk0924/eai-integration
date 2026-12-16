#!/bin/bash
set -e
sqlplus -s "${APP_USER}/${APP_USER_PASSWORD}@//localhost/FREEPDB1" <<EOF
WHENEVER SQLERROR EXIT FAILURE
@/schema/01-schema.sql
EXIT
EOF
