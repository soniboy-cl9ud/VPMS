param(
    [string]$MySqlBin = 'C:\Program Files\MySQL\MySQL Server 8.4\bin',
    [string]$MavenCache = ''
)
$ErrorActionPreference = 'Stop'
if ($env:VPMS_DB_URL -or $env:VPMS_DB_USER -or $env:VPMS_DB_PASSWORD) {
    throw 'Remove VPMS_DB_* overrides from this test terminal to keep checks isolated.'
}
$projectRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).Path
$testRoot = Join-Path $projectRoot ('target\overstay-mysql-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $testRoot -Force | Out-Null
$pipe = 'VPMS_Test_' + [Guid]::NewGuid().ToString('N')
$client = Join-Path $MySqlBin 'mysql.exe'
$server = Join-Path $MySqlBin 'mysqld.exe'
$serverProcess = $null
$secret = [Guid]::NewGuid().ToString('N') + [Guid]::NewGuid().ToString('N')
$clientArgs = @('--no-defaults', '--protocol=PIPE', "--socket=$pipe", '-u', 'root', '--skip-password', '--batch', '--raw')
try {
    & $server --no-defaults --initialize-insecure "--basedir=$(Split-Path $MySqlBin -Parent)" "--datadir=$testRoot\data" "--log-error=$testRoot\initialize.log"
    if ($LASTEXITCODE -ne 0) { throw 'Isolated MySQL initialization failed; inspect target logs.' }
    $serverArgs = @('--no-defaults', "--basedir=`"$(Split-Path $MySqlBin -Parent)`"", "--datadir=`"$testRoot\data`"",
        '--enable-named-pipe', "--socket=$pipe", '--skip-networking', '--mysqlx=OFF', '--skip-log-bin',
        '--innodb-buffer-pool-size=64M', '--console')
    $serverProcess = Start-Process -FilePath $server -ArgumentList $serverArgs -WindowStyle Hidden -PassThru `
        -RedirectStandardError "$testRoot\server-error.log" -RedirectStandardOutput "$testRoot\server-output.log"
    $ready = $false
    for ($attempt=0; $attempt -lt 30; $attempt++) {
        & $client @clientArgs --execute='SELECT 1' *> "$testRoot\ready.log"
        if ($LASTEXITCODE -eq 0) { $ready=$true; break }
        if ($serverProcess.HasExited) { break }
        Start-Sleep -Milliseconds 300
    }
    if (-not $ready) { throw 'Isolated MySQL did not start; inspect target logs.' }
    $sqlRoot = $projectRoot.Replace('\','/')
    # Load the real finalizer definition for the collision test without calling it yet.
    $finalizerSource = [IO.File]::ReadAllText((Join-Path $projectRoot 'database\finalize_samples.sql'))
    $callIndex = $finalizerSource.IndexOf('CALL sp_finalize_sample_labels()$$', [StringComparison]::Ordinal)
    if ($callIndex -lt 0) { throw 'Sample finalizer entry point missing.' }
    [IO.File]::WriteAllText((Join-Path $testRoot 'sample-finalizer-definition.sql'),
        $finalizerSource.Substring(0,$callIndex) + "`nDELIMITER ;`n", [Text.UTF8Encoding]::new($false))
    $testSqlRoot = $testRoot.Replace('\','/')
    $bootstrap = @"
SOURCE $sqlRoot/database/schema.sql;
SOURCE $sqlRoot/database/seed_data.sql;
SOURCE $sqlRoot/database/test_queries.sql;
SOURCE $sqlRoot/database/access_control.sql;
SOURCE $sqlRoot/database/runtime_health_check_grant.sql;
CREATE TABLE vpms.overstay_test_guard (marker VARCHAR(40) PRIMARY KEY);
INSERT INTO vpms.overstay_test_guard VALUES ('ISOLATED_OVERSTAY_TEST_ONLY');
GRANT SELECT ON vpms.overstay_test_guard TO 'vpms_runtime';
SOURCE $sqlRoot/database/migrations/001_overstay.sql;
SOURCE $sqlRoot/database/migrations/001_overstay.sql;
SOURCE $sqlRoot/database/tests/overstay_test.sql;
SOURCE $sqlRoot/database/tests/payment_test_setup.sql;
SOURCE $sqlRoot/database/tests/fine_test_setup.sql;
SOURCE $sqlRoot/database/migrations/002_slot_management.sql;
SOURCE $sqlRoot/database/migrations/002_slot_management.sql;
SOURCE $sqlRoot/database/demo_capacity.sql;
SET @demo_sessions=(SELECT COUNT(*) FROM vpms.parking_session);
SET @demo_slots=(SELECT COUNT(*) FROM vpms.parking_slot);
SET @demo_payments=(SELECT COUNT(*) FROM vpms.payment);
SET @demo_audit=(SELECT COUNT(*) FROM vpms.audit_log);
SOURCE $sqlRoot/database/demo_capacity.sql;
SOURCE $sqlRoot/database/tests/demo_capacity_test.sql;
SOURCE $sqlRoot/database/tests/sample_labels_legacy_fixture.sql;
SOURCE $testSqlRoot/sample-finalizer-definition.sql;
SOURCE $sqlRoot/database/tests/sample_labels_collision_test.sql;
SOURCE $sqlRoot/database/finalize_samples.sql;
SOURCE $sqlRoot/database/finalize_samples.sql;
SOURCE $sqlRoot/database/tests/sample_labels_test.sql;
SOURCE $sqlRoot/database/demo_capacity.sql;
SOURCE $sqlRoot/database/tests/sample_labels_test.sql;
SOURCE $sqlRoot/database/tests/report_test_setup.sql;
CREATE USER 'vpms_test'@'localhost' IDENTIFIED BY '$secret';
GRANT 'vpms_runtime' TO 'vpms_test'@'localhost';
SET DEFAULT ROLE 'vpms_runtime' TO 'vpms_test'@'localhost';
"@
    $bootstrapPath = Join-Path $testRoot 'bootstrap.sql'
    [IO.File]::WriteAllText($bootstrapPath, $bootstrap, [Text.UTF8Encoding]::new($false))
    & $client @clientArgs "--execute=SOURCE $($bootstrapPath.Replace('\','/'))" *> "$testRoot\sql-results.log"
    $sqlExit = $LASTEXITCODE
    $sqlErrors = Select-String -LiteralPath "$testRoot\sql-results.log" -Pattern '^ERROR'
    if ($sqlExit -ne 0 -or $sqlErrors) { throw 'SQL integration checks failed; inspect target/sql-results.log.' }
    Select-String -LiteralPath "$testRoot\sql-results.log" -Pattern 'PASS:|installed:' | ForEach-Object { $_.Line }
    $pipePath = [Uri]::EscapeDataString("\\.\pipe\$pipe")
    $testConfig = Join-Path $testRoot 'database.properties'
    $testProperties = @"
db.url=jdbc:mysql://localhost/vpms?socketFactory=com.mysql.cj.protocol.NamedPipeSocketFactory&PATH=$pipePath&sslMode=DISABLED&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&connectTimeout=5000&socketTimeout=10000
db.username=vpms_test
db.password=$secret
"@
    [IO.File]::WriteAllText($testConfig, $testProperties, [Text.UTF8Encoding]::new($false))
    $mavenArgs = @('-B', '-ntp', '-f', (Join-Path $projectRoot 'pom.xml'), "-Dvpms.config=$testConfig",
        '-Dtest=*Test', '-Dvpms.db.tests=true', '-Dvpms.ui.tests=true', '-Dvpms.overstay.tests=true', '-Dvpms.payment.tests=true', '-Dvpms.fine.tests=true', '-Dvpms.slot.tests=true', '-Dvpms.report.tests=true', 'verify')
    if ($MavenCache) { $mavenArgs = @("-Dmaven.repo.local=$MavenCache") + $mavenArgs }
    & mvn @mavenArgs
    if ($LASTEXITCODE -ne 0) { throw 'Java/JDBC/desktop checks failed.' }
} finally {
    # Remove transient credentials; retain non-secret test evidence under ignored target/.
    foreach ($name in @('bootstrap.sql', 'database.properties')) {
        $credentialPath = Join-Path $testRoot $name
        if (Test-Path -LiteralPath $credentialPath) { Remove-Item -LiteralPath $credentialPath -Force }
    }
    $secret = $null
    if ($serverProcess -and -not $serverProcess.HasExited) {
        & (Join-Path $MySqlBin 'mysqladmin.exe') --no-defaults --protocol=PIPE "--socket=$pipe" -u root --skip-password shutdown *> "$testRoot\shutdown.log"
        if (-not $serverProcess.WaitForExit(10000)) { throw 'Isolated MySQL has not shut down; inspect test logs.' }
    }
}
