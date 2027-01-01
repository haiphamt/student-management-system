package com.example.smsbe.importdata;

import com.example.smsbe.access.Access;
import com.example.smsbe.access.AccountUsername;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static com.example.smsbe.importdata.WorkbookInput.*;

@Service
public class SchoolImport {
    private static final Map<String, String> TERM_STATES = Map.of(
            "du kien", "PLANNED", "dang mo", "OPEN", "da dong", "CLOSED",
            "planned", "PLANNED", "open", "OPEN", "closed", "CLOSED");
    private static final Map<String, String> STUDENT_STATES = Map.of(
            "dang hoat dong", "ACTIVE", "da nghi", "INACTIVE", "active", "ACTIVE", "inactive", "INACTIVE");
    private static final Map<String, String> ROLES = Map.of(
            "quan tri", Access.ADMIN, "giao vu", Access.ACADEMIC_STAFF,
            "giao vien", Access.TEACHER, "hoc sinh", Access.STUDENT,
            "admin", Access.ADMIN, "academic_staff", Access.ACADEMIC_STAFF,
            "teacher", Access.TEACHER, "student", Access.STUDENT);

    public record Result(boolean canImport, boolean committed, Map<String, Integer> counts, List<Issue> issues) {}

    // Keep the identity of a planned row while its database ID is still unknown.
    private static final class Ref {
        private int id;
        Ref(int id) { this.id = id; }
        boolean planned() { return id == 0; }
    }

    private record TermKey(String year, int term) {}
    private record Term(Ref id, LocalDate start, LocalDate end, String status, int minAge, int maxAge, int maxSize) {}
    private record ClassKey(TermKey term, String name) {}
    private record Classroom(Ref id, int gradeId) {}
    private record SubjectKey(TermKey term, String code) {}
    private record Subject(Ref id, String name, BigDecimal weight) {}
    private record CatalogSubject(String id, String name, boolean active, boolean qualitative) {}
    private record Student(Ref id, String sourceCode, String name, String gender, LocalDate birth, String address,
                           String email, String state, LocalDate admitted, boolean deleted) {}
    private record MemberKey(TermKey term, Ref student) {}
    private record Membership(Ref classroom, boolean active) {}
    private record Account(Ref id, String name, String role, Ref student) {}
    private record Teacher(Line line, String username, String name, String subject) {}
    private record Assignment(Ref classroom, Ref subject, Ref teacher) {}

    private final JdbcTemplate db;

    public SchoolImport(JdbcTemplate db) {
        this.db = db;
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public Result plan(Input workbook, boolean commit) {
        return execute(workbook, commit, false);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public Result planAdmissions(Input workbook, boolean commit) {
        return execute(workbook, commit, true);
    }

    private Result execute(Input workbook, boolean commit, boolean admissionsOnly) {
        var plan = new Plan(workbook, admissionsOnly);
        if (!workbook.issues().isEmpty()) return plan.result(false);
        if (commit) db.queryForList("SELECT config_key FROM global_config WHERE config_key='maxTotal' FOR UPDATE");
        if (admissionsOnly) {
            plan.loadTerms();
            plan.loadStudents();
            plan.each(STUDENTS, plan::student);
        } else {
            plan.snapshot();
            plan.process();
        }
        boolean ready = plan.issues.isEmpty();
        if (ready && commit) plan.writes.forEach(Runnable::run);
        return plan.result(ready && commit);
    }

    private final class Plan {
        private final Input workbook;
        private final boolean admissionsOnly;
        private final List<Issue> issues;
        private final List<Runnable> writes = new ArrayList<>();
        private final Map<String, Integer> counts = new LinkedHashMap<>();
        private final Map<String, String> config = new HashMap<>();
        private final Map<Integer, Integer> grades = new HashMap<>();
        private final Map<String, Integer> roles = new HashMap<>();
        private final Map<String, Ref> years = new HashMap<>();
        private final Map<String, Line> workbookYears = new LinkedHashMap<>();
        private String currentYear;
        private final Map<TermKey, Term> terms = new LinkedHashMap<>();
        private final Map<ClassKey, Classroom> classes = new HashMap<>();
        private final Map<SubjectKey, Subject> subjects = new HashMap<>();
        private final Map<String, CatalogSubject> catalog = new HashMap<>();
        private final Map<String, Student> studentsByEmail = new HashMap<>();
        private final Map<String, Student> existingStudentCodes = new HashMap<>();
        private final Map<String, Student> studentsByCode = new HashMap<>();
        private final Map<MemberKey, Membership> memberships = new HashMap<>();
        private final Map<Ref, Integer> classSizes = new HashMap<>();
        private final Map<String, Teacher> teachers = new LinkedHashMap<>();
        private final Map<String, Account> accounts = new HashMap<>();
        private final Set<Ref> linkedStudents = new HashSet<>();
        private record TeachingSlot(Ref classroom, Ref subject) {}
        private final Set<TeachingSlot> occupied = new HashSet<>();
        private final Set<Assignment> assignments = new HashSet<>();
        private final Set<Object> seen = new HashSet<>();

        Plan(Input workbook, boolean admissionsOnly) {
            this.workbook = workbook;
            this.admissionsOnly = admissionsOnly;
            this.issues = new ArrayList<>(workbook.issues());
            (admissionsOnly ? List.of(STUDENTS) : SHEETS).forEach(sheet -> counts.put(sheet, 0));
        }

        Result result(boolean committed) {
            return new Result(issues.isEmpty(), committed, counts, issues);
        }

        void snapshot() {
            db.query("SELECT config_key,value FROM global_config", rs -> {
                config.put(rs.getString(1), rs.getString(2));
            });
            db.query("SELECT id,grade FROM grade", rs -> {
                grades.put(rs.getInt(2), rs.getInt(1));
            });
            db.query("SELECT id,code FROM app_role", rs -> {
                roles.put(rs.getString(2), rs.getInt(1));
            });
            db.query("SELECT id,year,is_current FROM school_year ORDER BY id", rs -> {
                String year = normalizeYear(rs.getString(2));
                years.put(year, new Ref(rs.getInt(1)));
                if (rs.getBoolean(3)) currentYear = year;
            });
            Map<Integer, TermKey> termById = loadTerms();
            Map<Integer, Ref> classroomById = new HashMap<>();
            Map<Integer, TermKey> classroomTerm = new HashMap<>();
            db.query("SELECT id,semester_id,grade_id,name FROM class_term ORDER BY id", rs -> {
                int id = rs.getInt(1);
                TermKey key = termById.get(rs.getInt(2));
                Ref ref = new Ref(id);
                classroomTerm.put(id, key);
                classroomById.put(id, ref);
                classes.put(new ClassKey(key, textKey(rs.getString(4))), new Classroom(ref, rs.getInt(3)));
            });
            Map<Integer, Ref> subjectById = new HashMap<>();
            db.query("SELECT id,semester_id,subject_id,subject_name,weight FROM semester_subject ORDER BY id", rs -> {
                Ref ref = new Ref(rs.getInt(1));
                subjectById.put(ref.id, ref);
                subjects.put(new SubjectKey(termById.get(rs.getInt(2)), codeKey(rs.getString(3))),
                        new Subject(ref, rs.getString(4), rs.getBigDecimal(5)));
            });
            db.query("SELECT id,name,is_active,qualitative FROM subject", rs -> {
                String id = rs.getString(1);
                catalog.put(codeKey(id), new CatalogSubject(id, rs.getString(2), rs.getBoolean(3), rs.getBoolean(4)));
            });
            Map<Integer, Ref> studentById = loadStudents();
            db.query("SELECT class_term_id,student_id,valid_to FROM class_detail ORDER BY valid_to ASC,id DESC", rs -> {
                int classroom = rs.getInt(1);
                var key = new MemberKey(classroomTerm.get(classroom), studentById.get(rs.getInt(2)));
                Ref ref = classroomById.get(classroom);
                boolean active = rs.getObject(3, LocalDateTime.class) == null;
                memberships.putIfAbsent(key, new Membership(ref, active));
                if (active) classSizes.merge(ref, 1, Integer::sum);
            });
            Map<Integer, Ref> accountById = new HashMap<>();
            db.query("""
                    SELECT u.id,u.username,u.display_name,r.code,u.student_id
                    FROM app_user u JOIN app_role r ON r.id=u.role_id ORDER BY u.id
                    """, rs -> {
                Ref ref = new Ref(rs.getInt(1));
                accountById.put(ref.id, ref);
                Ref student = studentById.get(rs.getObject(5, Integer.class));
                accounts.put(codeKey(rs.getString(2)), new Account(ref, rs.getString(3), rs.getString(4), student));
                if (student != null) linkedStudents.add(student);
            });
            db.query("SELECT class_term_id,semester_subject_id,teacher_user_id,is_active FROM teaching_assignment", rs -> {
                if (rs.getBoolean(4)) occupied.add(new TeachingSlot(classroomById.get(rs.getInt(1)), subjectById.get(rs.getInt(2))));
                assignments.add(new Assignment(classroomById.get(rs.getInt(1)), subjectById.get(rs.getInt(2)),
                        accountById.get(rs.getInt(3))));
            });
        }

        private Map<Integer, TermKey> loadTerms() {
            Map<Integer, TermKey> termById = new HashMap<>();
            db.query("""
                    SELECT s.id,y.year,s.term,s.start_date,s.end_date,s.status,s.min_age,s.max_age,s.max_class_size
                    FROM semester s JOIN school_year y ON y.id=s.school_year_id ORDER BY s.id
                    """, rs -> {
                int id = rs.getInt(1);
                String year = rs.getString(2);
                var key = new TermKey(admissionsOnly ? year : normalizeYear(year), rs.getInt(3));
                termById.put(id, key);
                terms.put(key, new Term(new Ref(id), rs.getObject(4, LocalDate.class), rs.getObject(5, LocalDate.class),
                        rs.getString(6), rs.getInt(7), rs.getInt(8), rs.getInt(9)));
            });
            return termById;
        }

        private Map<Integer, Ref> loadStudents() {
            Map<Integer, Ref> studentById = new HashMap<>();
            db.query("SELECT id,name,gender,dob,address,email,status,admitted_on,deleted_at,source_code FROM student ORDER BY id", rs -> {
                Ref ref = new Ref(rs.getInt(1));
                studentById.put(ref.id, ref);
                String email = codeKey(rs.getString(6));
                var student = new Student(ref, rs.getString(10), rs.getString(2), rs.getString(3),
                        rs.getObject(4, LocalDate.class), rs.getString(5), email, rs.getString(7),
                        rs.getObject(8, LocalDate.class), rs.getObject(9, LocalDateTime.class) != null);
                studentsByEmail.put(email, student);
                if (student.sourceCode() != null) existingStudentCodes.put(codeKey(student.sourceCode()), student);
            });
            return studentById;
        }

        void process() {
            each(TERMS, this::term);
            workbookYears.forEach((year, line) -> {
                if (!terms.containsKey(new TermKey(year, 0)) || !terms.containsKey(new TermKey(year, 1))) {
                    issue(issues, line.sheet(), line.row(), "Năm học cần có đủ học kỳ 1 và 2.");
                }
            });
            each(CLASSES, this::classroom);
            each(SUBJECTS, this::subject);
            each(STUDENTS, this::student);
            if (issues.stream().anyMatch(issue -> List.of(TERMS, CLASSES, SUBJECTS, STUDENTS).contains(issue.sheet()))) return;
            each(MEMBERSHIPS, this::membership);
            each(TEACHERS, this::teacher);
            each(ACCOUNTS, this::account);
            verifyTeachers();
            each(ASSIGNMENTS, this::assignment);
        }

        void each(String sheet, Consumer<Line> parse) {
            seen.clear();
            for (Line line : workbook.rows().getOrDefault(sheet, List.of())) {
                try {
                    parse.accept(line);
                } catch (RowError error) {
                    issue(issues, line.sheet(), line.row(), line.excelColumn(error.column), error.getMessage());
                }
            }
        }

        void term(Line line) {
            TermKey key = termKey(line);
            workbookYears.putIfAbsent(key.year(), line);
            unique(key, "Năm học và học kỳ");
            LocalDate start = line.date(2);
            LocalDate end = line.date(3);
            int firstYear = Integer.parseInt(key.year().substring(0, 4));
            check(start.isBefore(end) && start.getYear() >= firstYear && end.getYear() <= firstYear + 1,
                    "Ngày bắt đầu và ngày kết thúc phải tăng dần và nằm trong năm học.");
            String status = choose(TERM_STATES, line.text(4), "Trạng thái học kỳ");
            String flag = textKey(line.text(5));
            check(Set.of("co", "khong", "yes", "no", "true", "false").contains(flag),
                    "Năm hiện hành cần chọn Có hoặc Không.");
            boolean current = Set.of("co", "yes", "true").contains(flag);
            Line first = workbookYears.get(key.year());
            String initialFlag = textKey(first.text(5));
            check(current == Set.of("co", "yes", "true").contains(initialFlag),
                    "Hai học kỳ của cùng một năm phải chọn thống nhất năm hiện hành.");

            Ref existingYear = years.get(key.year());
            if (existingYear != null) {
                check(current == key.year().equals(currentYear),
                        "Năm hiện hành trong tệp khác CSDL. Chỉnh năm hiện hành ở màn Quản lý năm học trước khi nhập.");
            } else if (current) {
                check(currentYear == null || key.year().equals(currentYear),
                        "CSDL đang có năm hiện hành khác. Chỉnh năm hiện hành trước khi nhập.");
            }
            Term existing = terms.get(key);
            if (existing != null) {
                check(existing.start().equals(start) && existing.end().equals(end) && existing.status().equals(status),
                        "Học kỳ đã có lịch hoặc trạng thái khác trong CSDL.");
                return;
            }
            check(terms.values().stream().noneMatch(other -> !start.isAfter(other.end()) && !end.isBefore(other.start())),
                    "Lịch học kỳ chồng lấn với học kỳ khác.");
            Term sibling = terms.get(new TermKey(key.year(), 1 - key.term()));
            check(sibling == null || (key.term() == 0 ? end.isBefore(sibling.start()) : start.isAfter(sibling.end())),
                    "Học kỳ 1 phải kết thúc trước học kỳ 2.");

            Ref year = existingYear;
            if (year == null) {
                year = insert("INSERT INTO school_year(year,is_current) VALUES(?,?)", () -> args(key.year(), current));
                years.put(key.year(), year);
                if (current) currentYear = key.year();
            }
            Ref savedYear = year;
            Ref id = insert("""
                    INSERT INTO semester(school_year_id,term,start_date,end_date,status,min_age,max_age,max_class_size,
                    subject_pass_score,term_pass_score,score_scale,subject_formula) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                    """, () -> args(savedYear.id, key.term(), start, end, status,
                    cfg("minAge", "15"), cfg("maxAge", "20"), cfg("maxTotal", "40"), cfg("minScorePass", "5"),
                    cfg("termPassScore", "5"), cfg("scoreScale", "1"), "WEIGHTED_PER_SCORE"));
            terms.put(key, new Term(id, start, end, status, Integer.parseInt(cfg("minAge", "15")),
                    Integer.parseInt(cfg("maxAge", "20")), Integer.parseInt(cfg("maxTotal", "40"))));
            increment(TERMS);
        }

        void classroom(Line line) {
            TermKey termKey = termKey(line);
            Term term = requireTerm(termKey);
            Integer grade = grades.get(line.integer(2));
            check(grade != null, "Khối lớp chưa có trong danh mục.");
            String name = line.required(3, 255);
            var key = new ClassKey(termKey, textKey(name));
            unique(key, "Tên lớp trong học kỳ");
            Classroom existing = classes.get(key);
            if (existing != null) {
                check(existing.gradeId() == grade, "Tên lớp đã có nhưng thuộc khối khác.");
                return;
            }
            editable(term);
            Ref id = insert("INSERT INTO class_term(semester_id,grade_id,name) VALUES(?,?,?)",
                    () -> args(term.id().id, grade, name));
            classes.put(key, new Classroom(id, grade));
            increment(CLASSES);
        }

        void subject(Line line) {
            TermKey termKey = termKey(line);
            Term term = requireTerm(termKey);
            String code = codeKey(line.required(2, 255));
            String name = line.required(3, 255);
            BigDecimal weight = line.weight(4);
            var key = new SubjectKey(termKey, code);
            unique(key, "Mã môn trong học kỳ");
            Subject existing = subjects.get(key);
            if (existing != null) {
                check(existing.name().equals(name) && existing.weight().compareTo(weight) == 0,
                        "Môn đã áp dụng với tên hoặc hệ số khác.");
                return;
            }
            var item = catalog.get(code);
            check(item != null && item.active(), "Mã môn chưa có trong danh mục đang sử dụng.");
            check(item.name().equals(name), "Tên môn không khớp tên trong danh mục.");
            check(subjects.entrySet().stream().noneMatch(entry -> entry.getKey().term().equals(termKey)
                    && textKey(entry.getValue().name()).equals(textKey(name))),
                    "Tên môn đã được sử dụng trong cùng học kỳ.");
            editable(term);
            Ref id = insert("INSERT INTO semester_subject(semester_id,subject_id,subject_name,weight,qualitative) VALUES(?,?,?,?,?)",
                    () -> args(term.id().id, item.id(), name, weight, item.qualitative()));
            subjects.put(key, new Subject(id, name, weight));
            increment(SUBJECTS);
        }

        void student(Line line) {
            String sourceCode = admissionsOnly ? null : line.required(0, 100);
            String code = sourceCode == null ? null : codeKey(sourceCode);
            if (code != null && !seen.add("code:" + code)) throw invalid(0, "Mã học sinh nguồn bị trùng trong tệp.");
            String name = line.required(1, 255);
            String gender = Map.of("nam", "M", "nu", "F", "m", "M", "f", "F").get(textKey(line.text(2)));
            if (gender == null) throw invalid(2, "Giới tính cần là Nam hoặc Nữ.");
            LocalDate birth = line.date(3);
            LocalDate admitted = line.date(4);
            if (birth.isAfter(admitted)) throw invalid(3, "Ngày sinh không được sau ngày tiếp nhận.");
            if (admitted.isAfter(LocalDate.now())) throw invalid(4, "Ngày tiếp nhận không được nằm trong tương lai.");
            String email = line.required(5, 255).toLowerCase(Locale.ROOT);
            if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) throw invalid(5, "Email không đúng định dạng.");
            if (!seen.add("email:" + email)) throw invalid(5, "Email học sinh bị trùng trong tệp.");
            String address = line.required(6, 255);
            String state = admissionsOnly && line.text(7).isBlank() ? "ACTIVE" : STUDENT_STATES.get(textKey(line.text(7)));
            if (admissionsOnly && !"ACTIVE".equals(state)) {
                throw invalid(7, "Hồ sơ tiếp nhận mới phải ở trạng thái Đang hoạt động.");
            }
            if (state == null) throw invalid(7, "Trạng thái học sinh không hợp lệ.");
            Student existingByEmail = studentsByEmail.get(email);
            Student existingByCode = existingStudentCodes.get(code);
            Student existing = existingByCode == null ? existingByEmail : existingByCode;
            if (existing != null) {
                boolean same = (code == null || existing.sourceCode() == null || codeKey(existing.sourceCode()).equals(code))
                                && !existing.deleted() && existing.email().equals(email)
                                && existing.name().equals(name) && existing.gender().equals(gender)
                                && existing.birth().equals(birth) && existing.address().equals(address)
                                && existing.state().equals(state) && existing.admitted().equals(admitted);
                if (!same) {
                    if (admissionsOnly) throw invalid(5, "Email đã gắn với hồ sơ hiện có. Hãy đối chiếu hồ sơ trước khi nhập.");
                    throw invalid(existingByCode == null ? 5 : 0,
                            "Mã học sinh hoặc email đã gắn với hồ sơ hiện có. Hãy đối chiếu hồ sơ trước khi nhập.");
                }
                if (admissionsOnly) return;
                studentsByCode.put(code, existing);
                if (existing.sourceCode() == null) {
                    writes.add(() -> db.update("UPDATE student SET source_code=? WHERE id=? AND source_code IS NULL",
                            sourceCode, existing.id().id));
                    increment(STUDENTS);
                }
                return;
            }

            List<Term> admissionTerms = terms.values().stream()
                    .filter(term -> !admitted.isBefore(term.start()) && !admitted.isAfter(term.end())).toList();
            if (admissionTerms.size() != 1) throw invalid(4, "Ngày tiếp nhận cần thuộc đúng một học kỳ.");
            Term admission = admissionTerms.get(0);
            if (admissionsOnly && !"OPEN".equals(admission.status())) {
                throw invalid(4, "Chỉ được tiếp nhận học sinh trong học kỳ đang mở.");
            }
            int age = Period.between(birth, admitted).getYears();
            if (age < admission.minAge() || age > admission.maxAge()) {
                throw invalid(3, "Tuổi nằm ngoài quy định của học kỳ tiếp nhận.");
            }
            Ref id = insert("INSERT INTO student(source_code,name,gender,dob,address,email,status,admitted_on) VALUES(?,?,?,?,?,?,?,?)",
                    () -> args(sourceCode, name, gender, birth, address, email, state, admitted));
            Student student = new Student(id, sourceCode, name, gender, birth, address, email, state, admitted, false);
            studentsByEmail.put(email, student);
            if (code != null) studentsByCode.put(code, student);
            increment(STUDENTS);
        }

        void membership(Line line) {
            TermKey termKey = termKey(line);
            Term term = requireTerm(termKey);
            Classroom classroom = requireClass(termKey, line.required(2, 255));
            Student student = requireStudent(line.required(3, 100));
            var key = new MemberKey(termKey, student.id());
            unique(key, "Học sinh trong học kỳ");
            Membership existing = memberships.get(key);
            if (existing != null) {
                check(existing.active() && existing.classroom() == classroom.id(),
                        "Học sinh đã có phân lớp khác hoặc đã rời lớp trong học kỳ.");
                return;
            }
            editable(term);
            check("ACTIVE".equals(student.state()), "Chỉ xếp lớp cho học sinh đang hoạt động.");
            check(!student.admitted().isAfter(term.end()), "Học sinh được tiếp nhận sau học kỳ.");
            int size = classSizes.getOrDefault(classroom.id(), 0);
            check(size < term.maxSize(), "Lớp sẽ vượt quá " + term.maxSize() + " học sinh.");
            LocalDate date = student.admitted().isAfter(term.start()) ? student.admitted() : term.start();
            insert("INSERT INTO class_detail(class_term_id,student_id,valid_from) VALUES(?,?,?)",
                    () -> args(classroom.id().id, student.id().id, date.atStartOfDay()));
            memberships.put(key, new Membership(classroom.id(), true));
            classSizes.put(classroom.id(), size + 1);
            increment(MEMBERSHIPS);
        }

        void teacher(Line line) {
            String code = codeKey(line.required(0, 100));
            unique("code:" + code, "Mã giáo viên");
            String name = line.required(1, 255);
            String username = username(line, 2);
            unique("login:" + username, "Tên đăng nhập giáo viên");
            String subject = codeKey(line.required(3, 255));
            check(catalog.containsKey(subject), "Mã môn của giáo viên chưa có trong danh mục.");
            teachers.put(code, new Teacher(line, username, name, subject));
        }

        void account(Line line) {
            String username = username(line, 0);
            unique("account:" + username, "Tên đăng nhập");
            String name = line.required(1, 255);
            String role = choose(ROLES, line.text(2), "Vai trò");
            Integer roleId = roles.get(role);
            check(roleId != null, "Vai trò chưa được cấu hình trong hệ thống.");
            String code = line.text(3);
            check(Access.STUDENT.equals(role) == !code.isBlank(),
                    "Chỉ tài khoản học sinh mới có mã hồ sơ học sinh và cần khai báo mã này.");
            Student student = code.isBlank() ? null : requireStudent(code);
            Ref studentRef = student == null ? null : student.id();
            Account existing = accounts.get(username);
            if (existing != null) {
                check(existing.name().equals(name) && existing.role().equals(role)
                                && Objects.equals(existing.student(), studentRef),
                        "Tài khoản đã có với họ tên, vai trò hoặc mã học sinh khác.");
                return;
            }
            check(!Access.ADMIN.equals(role),
                    "Không thể tạo tài khoản Quản trị từ tệp nhập tổng hợp. Hãy tạo tài khoản trong mục Quản lý tài khoản.");
            if (student != null) {
                check(student.name().equals(name), "Họ tên tài khoản không khớp hồ sơ học sinh.");
                check(linkedStudents.add(studentRef), "Học sinh đã có tài khoản khác.");
            }
            Ref id = insert("""
                    INSERT INTO app_user(role_id,student_id,display_name,username,password_hash,is_active)
                    VALUES(?,?,?,?,?,FALSE)
                    """, () -> args(roleId, studentRef == null ? null : studentRef.id, name, username, Access.UNCONFIGURED_PASSWORD));
            accounts.put(username, new Account(id, name, role, studentRef));
            increment(ACCOUNTS);
        }

        void verifyTeachers() {
            for (Teacher teacher : teachers.values()) {
                Account account = accounts.get(teacher.username());
                if (account == null || !Access.TEACHER.equals(account.role()) || !teacher.name().equals(account.name())) {
                    issue(issues, TEACHERS, teacher.line().row(), "Cần tài khoản cùng họ tên, tên đăng nhập và vai trò Giáo viên.");
                } else if (account.id().planned()) {
                    increment(TEACHERS);
                }
            }
        }

        void assignment(Line line) {
            TermKey termKey = termKey(line);
            Term term = requireTerm(termKey);
            Classroom classroom = requireClass(termKey, line.required(2, 255));
            String subjectCode = codeKey(line.required(3, 255));
            Subject subject = subjects.get(new SubjectKey(termKey, subjectCode));
            check(subject != null, "Môn chưa được áp dụng trong học kỳ.");
            Teacher teacher = teachers.get(codeKey(line.required(4, 100)));
            check(teacher != null, "Mã giáo viên cần có trong trang Giáo viên.");
            check(teacher.subject().equals(subjectCode), "Mã môn không khớp với danh mục giáo viên trong tệp.");
            Account account = accounts.get(teacher.username());
            check(account != null && Access.TEACHER.equals(account.role()) && teacher.name().equals(account.name()),
                    "Giáo viên chưa có tài khoản khớp với danh sách.");
            var key = new Assignment(classroom.id(), subject.id(), account.id());
            unique(key, "Phân công giáo viên, lớp và môn học");
            var slot = new TeachingSlot(classroom.id(), subject.id());
            unique(slot, "Lớp và môn học trong học kỳ");
            if (assignments.contains(key)) return;
            check(occupied.add(slot), "Môn này đã có giáo viên phụ trách trong lớp và học kỳ đã chọn.");
            editable(term);
            insert("INSERT INTO teaching_assignment(teacher_user_id,class_term_id,semester_subject_id) VALUES(?,?,?)",
                    () -> args(account.id().id, classroom.id().id, subject.id().id));
            assignments.add(key);
            increment(ASSIGNMENTS);
        }

        private Classroom requireClass(TermKey term, String name) {
            Classroom classroom = classes.get(new ClassKey(term, textKey(name)));
            check(classroom != null, "Lớp chưa có trong học kỳ này.");
            return classroom;
        }

        private Term requireTerm(TermKey key) {
            Term term = terms.get(key);
            check(term != null, "Năm học và học kỳ chưa được khai báo.");
            return term;
        }

        private Student requireStudent(String code) {
            Student student = studentsByCode.get(codeKey(code));
            check(student != null, "Mã học sinh cần có trong trang Học sinh.");
            return student;
        }

        private void unique(Object key, String label) {
            check(seen.add(key), label + " bị trùng trong tệp.");
        }

        private String cfg(String key, String fallback) {
            return config.getOrDefault(key, fallback);
        }

        private void increment(String sheet) {
            counts.merge(sheet, 1, Integer::sum);
        }

        private Ref insert(String sql, Supplier<List<Object>> values) {
            Ref id = new Ref(0);
            writes.add(() -> {
                var key = new GeneratedKeyHolder();
                db.update(connection -> {
                    var statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
                    List<Object> arguments = values.get();
                    for (int i = 0; i < arguments.size(); i++) statement.setObject(i + 1, arguments.get(i));
                    return statement;
                }, key);
                id.id = Objects.requireNonNull(key.getKey()).intValue();
            });
            return id;
        }
    }

    private static TermKey termKey(Line line) {
        String year = normalizeYear(line.required(0, 20));
        check(year.matches("20[0-9]{2}-20[0-9]{2}")
                        && Integer.parseInt(year.substring(5)) == Integer.parseInt(year.substring(0, 4)) + 1,
                "Năm học cần có dạng 2026-2027 và hai năm liên tiếp.");
        int term = line.integer(1);
        check(term == 1 || term == 2, "Học kỳ cần là 1 hoặc 2.");
        return new TermKey(year, term - 1);
    }

    private static String username(Line line, int column) {
        String username = AccountUsername.normalize(line.required(column, 100));
        check(AccountUsername.isValid(username), AccountUsername.FORMAT_MESSAGE);
        return username;
    }

    private static String choose(Map<String, String> values, String input, String label) {
        String value = values.get(textKey(input));
        check(value != null, label + " không hợp lệ.");
        return value;
    }

    private static void editable(Term term) {
        check(term.id().planned() || !"CLOSED".equals(term.status()),
                "Học kỳ đang có trong CSDL đã đóng, không thể thêm dữ liệu.");
    }

    private static String normalizeYear(String year) {
        return year.strip().replace('–', '-').replace('—', '-').replaceAll("\\s+", "");
    }

    private static String codeKey(String code) {
        return code.strip().toLowerCase(Locale.ROOT);
    }

    private static List<Object> args(Object... values) {
        return Arrays.asList(values);
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw invalid(message);
    }
}
