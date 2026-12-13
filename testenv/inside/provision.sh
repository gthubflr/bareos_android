#!/bin/bash
set -euo pipefail
VER=$1
export DEBIAN_FRONTEND=noninteractive
apt-get install -qy --no-install-recommends /root/debs/*.deb

pg_ctlcluster 15 main start
C=/usr/lib/bareos/scripts
su postgres -c "$C/create_bareos_database" && su postgres -c "$C/make_bareos_tables" && su postgres -c "$C/grant_bareos_privileges"
pg_ctlcluster 15 main stop

E=/etc/bareos
D=$E/bareos-dir.d
rm -f $D/client/*.conf $D/job/*.conf $D/console/*.conf
# Der Katalog-Backup-Job entfaellt: er stoert die Tests.
mkdir -p $D/profile $D/console $D/user $D/job $D/client $D/fileset

cat > $D/client/bareos-fd.conf <<X
Client { Name = bareos-fd
  Address = localhost
  Password = "fdsecret"
}
X
cat > $D/fileset/TestData.conf <<X
FileSet { Name = "TestData"
  Include { Options { Signature = SHA1 }
    File = /srv/testdata
  }
}
X
cat > $D/job/jobs.conf <<X
Job { Name = "backup-bareos-fd"
  JobDefs = "DefaultJob"
  Client = "bareos-fd"
  FileSet = "TestData"
}
Job { Name = "Job mit Leerzeichen"
  JobDefs = "DefaultJob"
  Client = "bareos-fd"
  FileSet = "TestData"
}
Job { Name = "slow-job"
  JobDefs = "DefaultJob"
  Client = "bareos-fd"
  FileSet = "TestData"
  Allow Duplicate Jobs = yes
  RunScript { Runs When = Before
    Runs On Client = no
    Command = "/bin/sleep 45"
  }
}
Job { Name = "RestoreFiles"
  Type = Restore
  Client = "bareos-fd"
  FileSet = "TestData"
  Storage = File
  Pool = Incremental
  Messages = Standard
  Where = /tmp/bareos-restores
}
X
cat > $D/profile/webui-admin.conf <<X
Profile { Name = "webui-admin"
  CommandACL = !.bvfs_clear_cache, !.exit, !.sql, !configure, !create, !delete, !purge, !prune, !sqlquery, !umount, !unmount, *all*
  Job ACL = *all*
  Schedule ACL = *all*
  Catalog ACL = *all*
  Pool ACL = *all*
  Storage ACL = *all*
  Client ACL = *all*
  FileSet ACL = *all*
  Where ACL = *all*
  Plugin Options ACL = *all*
}
X
cat > $D/profile/limited.conf <<X
Profile { Name = "limited"
  CommandACL = list, llist, .api, .jobs, status, autodisplay
  Job ACL = *all*
  Schedule ACL = *all*
  Catalog ACL = *all*
  Pool ACL = *all*
  Storage ACL = *all*
  Client ACL = *all*
  FileSet ACL = *all*
}
X
# wie in der Webui-Dokumentation: TlsEnable = false
printf 'Console { Name = "admin"\n Password = "secret"\n Profile = "webui-admin"\n TlsEnable = false\n}\n' > $D/console/admin.conf
printf 'Console { Name = "limited"\n Password = "secret"\n Profile = "limited"\n TlsEnable = false\n}\n' > $D/console/limited.conf
printf 'Console { Name = "pam-user"\n Password = "secret"\n Use Pam Authentication = yes\n TlsEnable = false\n}\n' > $D/console/pam.conf
printf 'User { Name = "pamtest"\n Profile = "webui-admin"\n}\n' > $D/user/pamtest.conf
printf 'Console { Name = "tls-admin"\n Password = "secret"\n Profile = "webui-admin"\n}\n' > $D/console/tlsadmin.conf
# Nur fuer den Test des Protokollablaufs: jedes Kennwort von "pamtest" gilt.
printf 'auth requisite pam_succeed_if.so user = pamtest\nauth required pam_permit.so\naccount required pam_permit.so\n' > /etc/pam.d/bareos

if [ "$VER" = 23 ]; then
  F=/opt/fd/etc-fd
  mkdir -p $F/bareos-fd.d/{client,director,messages} /var/lib/bareos-fd
  printf 'Client { Name = bareos-fd\n Working Directory = /var/lib/bareos-fd\n}\n' > $F/bareos-fd.d/client/myself.conf
  printf 'Messages { Name = Standard\n director = bareos-dir = all, !skipped, !restored\n}\n' > $F/bareos-fd.d/messages/Standard.conf
  FDD=$F/bareos-fd.d
  cat > /etc/systemd/system/fd25.service <<X
[Service]
Environment=LD_LIBRARY_PATH=/opt/fd/usr/lib/bareos
ExecStart=/opt/fd/usr/sbin/bareos-fd -f -c /opt/fd/etc-fd
[Install]
WantedBy=multi-user.target
X
  systemctl enable fd25.service
else
  FDD=$E/bareos-fd.d
  rm -f $FDD/director/*.conf
fi
DIRNAME=$(grep -hoP '^\s*Name\s*=\s*"?\K[\w.-]+' $D/director/bareos-dir.conf | head -1)
printf 'Director { Name = %s\n Password = "fdsecret"\n}\n' "$DIRNAME" > $FDD/director/bareos-dir.conf

# Kein Mailversand: ohne Mailserver haengt der Director beim Schliessen der Nachrichten.
sed -i -E "/^[[:space:]]*(mail|operator)([[:space:]]*(command|on error|on success))?[[:space:]]*=/Id; /^[[:space:]]*(mailcommand|operatorcommand|mail command|operator command)[[:space:]]*=/Id" $D/messages/*.conf

# Datenbank per lokalem Socket (peer), unabhaengig von den Paketvorgaben
sed -i -E "/^[[:space:]]*db(address|password)[[:space:]]*=/Id" $D/catalog/*.conf

# Hostname des Containers ist nicht aufloesbar
sed -i "s/^\([[:space:]]*Address[[:space:]]*=\).*/\1 localhost/" $D/storage/*.conf

# Testdaten inkl. schwieriger Namen
T=/srv/testdata
mkdir -p "$T/viele" "$T/Ordner mit Leerzeichen"
echo hallo > "$T/Ordner mit Leerzeichen/Datei ä \"quote\".txt"
echo eins > "$T/a;b.txt"
head -c 200000 /dev/urandom > "$T/zufall.bin"
for i in $(seq -w 1 1500); do echo $i > "$T/viele/f$i"; done
mkdir -p /tmp/bareos-restores
chown -R root:bareos $E; chmod -R g+rX $E
