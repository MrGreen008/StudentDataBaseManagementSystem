import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

class ProvisionTeachingDemo {
    private static final Path DEMO = Path.of("backend/demo");
    private static final Path TARGET = Path.of("backend/target");
    private static final String THIRD_YEAR = "demo.student.year3";
    private static final String FOURTH_YEAR = "demo.student.year4";
    private static final String ANANYA = "demo.faculty.ananya-rao";
    private static final String NEEL = "demo.faculty.neel-kulkarni";
    private static final SecureRandom RANDOM = new SecureRandom();
    private record Person(String login,String name) {}
    private static final List<Person> PEOPLE = List.of(
            new Person("demo.instructor","Aditi Sen"),
            new Person("demo.student.year1","Meera Kulkarni (Demo)"),
            new Person("demo.student.year2","Neil Rao (Demo)"),
            new Person(THIRD_YEAR,"Ira Menon (Demo)"),
            new Person(FOURTH_YEAR,"Kabir Desai (Demo)"),
            new Person("demo.student.incoming","Tara Bansal (Demo)"));

    public static void main(String[] args) throws Exception {
        Path manifest = TARGET.resolve("portal-demo-logins.md");
        Map<String,String> known = readPasswords(TARGET.resolve("demo-student-logins.md"));
        known.putAll(readPasswords(manifest));
        var settings = new Properties();
        try (var reader = Files.newBufferedReader(Path.of(".env"))) {
            settings.load(reader);
        }
        String database = setting(settings,"POSTGRES_DB","vishvaya_students");
        if (!database.matches("[a-zA-Z0-9_]+")) throw new IllegalArgumentException("Expected a local database name.");
        int port=Integer.parseInt(setting(settings,"POSTGRES_PORT","5432"));
        if (port<1 || port>65535) throw new IllegalArgumentException("Invalid local PostgreSQL port.");
        PasswordEncoder encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
        try (Connection connection = DriverManager.getConnection("jdbc:postgresql://127.0.0.1:"+port+"/"+database,
                setting(settings,"POSTGRES_USER","vishvaya_app"),setting(settings,"POSTGRES_PASSWORD",""))) {
            connection.setAutoCommit(false);
            prepareRoster(connection,encoder);
            var rows = new StringBuilder("""
                    # Local portal demo sign-ins

                    These fictional accounts are for testing a local database on localhost. Each password belongs to this database.

                    | Portal | Name | Enrollment number | Username | Password |
                    | --- | --- | --- | --- | --- |
                    """);
            addAccount(connection,encoder,known,rows,FOURTH_YEAR,"demo-profile-4");
            addAccount(connection,encoder,known,rows,THIRD_YEAR,"demo-profile-3");
            addAccount(connection,encoder,known,rows,ANANYA,null);
            addAccount(connection,encoder,known,rows,NEEL,null);

            Files.createDirectories(TARGET);
            Path pending = Files.createTempFile(TARGET,"portal-demo-logins-",".pending");
            try {
                Files.writeString(pending,rows.toString());
                connection.commit();
                Files.move(pending,manifest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(pending);
            }
        }
        System.out.println("Updated the local teaching demo and wrote four sign-ins to the ignored manifest.");
    }

    private static void prepareRoster(Connection connection,PasswordEncoder encoder) throws Exception {
        try (var statement = connection.createStatement()) {
            try (var result = statement.executeQuery(
                    "SELECT 1 FROM flyway_schema_history WHERE version='14' AND success")) {
                if (!result.next()) throw new IllegalStateException("Start the local portal to apply Flyway V14 first.");
            }
            statement.execute("SELECT id FROM identity_lock WHERE id=1 FOR UPDATE");
            seedFreshDemo(connection,encoder);
            statement.execute("""
                    CREATE TEMP TABLE demo_roster_input (offering text PRIMARY KEY,login text UNIQUE,display_name text,
                        target_attendance int,password_hash text,issue_login boolean) ON COMMIT DROP
                    """);
            try (var insert = connection.prepareStatement("INSERT INTO demo_roster_input VALUES (?,?,?,?,?,?)")) {
                for (String line : Files.readAllLines(DEMO.resolve("faculty-roster.csv")).stream().skip(1).toList()) {
                    String[] fields = line.split(",",-1);
                    insert.setString(1,fields[0]);
                    insert.setString(2,fields[1]);
                    insert.setString(3,fields[2]);
                    insert.setInt(4,Integer.parseInt(fields[3]));
                    insert.setString(5,encoder.encode(password()));
                    insert.setBoolean(6,fields[1].equals(ANANYA) || fields[1].equals(NEEL));
                    insert.addBatch();
                }
                insert.executeBatch();
            }
            statement.execute(Files.readString(DEMO.resolve("faculty-attendance.sql")));
            statement.execute(Files.readString(DEMO.resolve("degree-plan.sql")));
            statement.execute(Files.readString(DEMO.resolve("faculty-workspace.sql")));
            seedClassmates(connection,encoder);
            seedFacultyProfile(connection,NEEL,"neel-kulkarni","I teach cloud computing and distributed systems, with an emphasis on practical deployment and reliability.",
                    "Trail walks and sketching system diagrams.","A Practical Guide to Reliable Classroom Deployments",
                    "Measuring recovery time in small teaching clusters","Workflow for visualising cloud failover in teaching labs");
            seedFacultyProfile(connection,ANANYA,"ananya-rao","I teach software architecture and help students design maintainable applications.",
                    "Reading, board games and mentoring design teams.","Software Architecture Studio Notes",
                    "Using architecture decisions to improve capstone collaboration","Interactive method for comparing software architecture trade-offs");
        }
    }

    private static void seedClassmates(Connection connection,PasswordEncoder encoder) throws Exception {
        var classmates=List.of("Mira Rao","Arjun Menon","Ishita Shah","Rohan Kulkarni","Diya Nair",
                "Kunal Iyer","Naina Joshi","Dev Patil","Tara Banerjee");
        try (var statement=connection.createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE cse8_demo_people(number text PRIMARY KEY,name text,password_hash text)
                    ON COMMIT DROP
                    """);
            try (var insert=connection.prepareStatement("INSERT INTO cse8_demo_people VALUES (?,?,?)")) {
                for (int index=0;index<classmates.size();index++) {
                    insert.setString(1,"0"+(index+1));
                    insert.setString(2,classmates.get(index)+" (Demo)");
                    insert.setString(3,encoder.encode(password()));
                    insert.addBatch();
                }
                insert.executeBatch();
            }
            statement.execute(Files.readString(DEMO.resolve("cse8-roster.sql")));
        }
    }

    private static void seedFacultyProfile(Connection connection,String login,String portrait,String bio,String interests,
                                           String publications,String research,String patents) throws Exception {
        try (var insert=connection.prepareStatement("""
                INSERT INTO faculty_portfolio(account_id,bio,interests,publications,research,patents,photo_data,created_by,updated_by)
                SELECT id,?,?,?,?,?,?,'SYSTEM','SYSTEM' FROM portal_account
                WHERE login=? AND role='FACULTY' AND created_by='SYSTEM' ON CONFLICT (account_id) DO NOTHING
                """)) {
            insert.setString(1,"Fictional demo profile. "+bio);
            insert.setString(2,interests);
            insert.setString(3,publications+" (fictional example)");
            insert.setString(4,research+" (fictional example)");
            insert.setString(5,patents+" (fictional example)");
            insert.setBytes(6,Files.readAllBytes(DEMO.resolve("portraits").resolve(portrait+".jpg")));
            insert.setString(7,login);
            insert.executeUpdate();
        }
    }

    private static void seedFreshDemo(Connection connection,PasswordEncoder encoder) throws Exception {
        try (var statement=connection.createStatement()) {
            try (var existing=statement.executeQuery("""
                    SELECT 1 FROM portal_account
                    WHERE login IN ('demo.instructor','demo.student.year1','demo.student.year2',
                                    'demo.student.year3','demo.student.year4','demo.student.incoming') LIMIT 1
                    """)) {
                if (existing.next()) return;
            }
            statement.execute("""
                    CREATE TEMP TABLE demo_people(stage int PRIMARY KEY,id uuid,login text,name text,password_hash text)
                        ON COMMIT DROP
                    """);
            try (var insert=connection.prepareStatement("INSERT INTO demo_people VALUES (?,?,?,?,?)")) {
                for (int stage=0;stage<PEOPLE.size();stage++) {
                    Person person=PEOPLE.get(stage);
                    insert.setInt(1,stage);
                    insert.setObject(2,UUID.randomUUID());
                    insert.setString(3,person.login());
                    insert.setString(4,person.name());
                    insert.setString(5,encoder.encode(password()));
                    insert.addBatch();
                }
                insert.executeBatch();
            }
            for (String seed : List.of("demo-students.sql","teaching-demo.sql","assessment-sequence.sql")) {
                statement.execute(Files.readString(DEMO.resolve(seed)));
            }
        }
    }

    private static void addAccount(Connection connection,PasswordEncoder encoder,Map<String,String> known,
                                   StringBuilder rows,String login,String profile) throws SQLException {
        String role=profile==null?"FACULTY":"STUDENT";
        try (var query=connection.prepareStatement("""
                SELECT a.id,a.display_name,a.password_hash,a.password_change_required,s.enrollment_number
                FROM portal_account a LEFT JOIN student_profile s ON s.account_id=a.id
                WHERE a.login=? AND a.role=? AND a.created_by='SYSTEM' AND a.enabled
                  AND s.code IS NOT DISTINCT FROM ? FOR UPDATE OF a
                """)) {
            query.setString(1,login);
            query.setString(2,role);
            query.setString(3,profile);
            try (var result=query.executeQuery()) {
                if (!result.next()) throw new IllegalStateException("Missing the expected synthetic "+role+" account.");
                String password=known.get(login);
                if (password==null || result.getBoolean("password_change_required")
                        || !encoder.matches(password,result.getString("password_hash"))) {
                    password=password();
                    try (var update=connection.prepareStatement("""
                            UPDATE portal_account SET password_hash=?,password_change_required=false,
                                security_version=security_version+1,updated_by='SYSTEM'
                            WHERE id=?
                            """)) {
                        update.setString(1,encoder.encode(password));
                        update.setObject(2,result.getObject("id"));
                        update.executeUpdate();
                    }
                }
                String link=role.equals("STUDENT")?"Student":"Faculty";
                String enrollment=profile==null?"—":result.getString("enrollment_number");
                rows.append("| [%s](http://localhost:8080/portal.html?role=%s) | %s | %s | `%s` | `%s` |%n"
                        .formatted(link,role,result.getString("display_name"),enrollment,login,password));
            }
        }
    }

    private static Map<String,String> readPasswords(Path file) throws Exception {
        Map<String,String> values=new LinkedHashMap<>();
        if (!Files.exists(file)) return values;
        var pattern=java.util.regex.Pattern.compile("\\| `(demo\\.(?:student|faculty)\\.[a-z0-9.-]+)` \\| `([A-Za-z0-9_-]+)` \\|");
        for (String line : Files.readAllLines(file)) {
            var match=pattern.matcher(line);
            if (match.find()) values.put(match.group(1),match.group(2));
        }
        return values;
    }

    private static String password() {
        byte[] entropy=new byte[18];
        RANDOM.nextBytes(entropy);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(entropy);
    }

    private static String setting(Properties properties,String name,String fallback) {
        String value=properties.getProperty(name,fallback).strip();
        if (value.length()>1 && (value.startsWith("\"") && value.endsWith("\"")
                || value.startsWith("'") && value.endsWith("'"))) return value.substring(1,value.length()-1);
        return value;
    }
}
