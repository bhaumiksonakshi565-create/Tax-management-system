import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/* All business logic. Each section matches one functional requirement (FR). */
public class TaxService {
    static final String STAFF_CODE = "STAFF123";   // needed to register as an officer
    static final double PENALTY_PER_MONTH = 0.02;  // 2% for every month (or part) late
    private static final String FILE = "data.db";

    private Database db = load();

    // ---------- FR1: Registration and Login ----------
    String register(Map<String, String> in) {
        String userId = need(in, "userId"), name = need(in, "name"), password = need(in, "password");
        String phone = need(in, "phone"), email = need(in, "email");
        if (db.users.containsKey(userId)) throw error("User ID already exists");
        if (password.length() < 6) throw error("Password must have at least 6 characters");
        if (!phone.matches("\\d{10}")) throw error("Phone number must be 10 digits");
        if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) throw error("Invalid email address");

        User u = new User();
        u.role = "OWNER";
        if ("OFFICER".equals(in.get("role"))) {
            if (!STAFF_CODE.equals(in.get("staffCode"))) throw error("Wrong staff code");
            u.role = "OFFICER";
        }
        u.userId = userId; u.name = name; u.phone = phone; u.email = email;
        u.salt = UUID.randomUUID().toString();
        u.passwordHash = hash(password, u.salt);
        db.users.put(userId, u);
        save();
        return "Registration successful. You can now log in.";
    }

    User login(Map<String, String> in) {
        User u = db.users.get(need(in, "userId"));
        String password = need(in, "password");
        if (u == null || !u.passwordHash.equals(hash(password, u.salt))) throw error("Invalid user ID or password");
        return u;
    }

    // ---------- FR2: Property Registration ----------
    String addProperty(User me, Map<String, String> in) {
        // An owner registers for himself/herself; an officer must give the owner's user ID
        String ownerId = isOfficer(me) ? need(in, "ownerId") : me.userId;
        User owner = db.users.get(ownerId);
        if (owner == null || isOfficer(owner)) throw error("Owner user ID not found");

        Property p = new Property();
        p.ownerId = ownerId;
        fillProperty(p, in, null);
        p.propertyId = "P" + db.nextProperty++;
        p.registeredOn = LocalDate.now();
        db.properties.put(p.propertyId, p);
        notifyUser(ownerId, "Property " + p.propertyId + " registered successfully.");
        save();
        return "Property registered. Property ID: " + p.propertyId;
    }

    // ---------- FR3: View and Update Property ----------
    Map<String, Object> viewProperty(User me, String propertyId) {
        return propertyRow(findProperty(me, propertyId));
    }

    String updateProperty(User me, Map<String, String> in) {
        Property p = findProperty(me, need(in, "propertyId"));
        fillProperty(p, in, p.propertyId);
        save();
        return "Property " + p.propertyId + " updated. Bills already generated are not changed.";
    }

    private void fillProperty(Property p, Map<String, String> in, String ownIdToIgnore) {
        String address = need(in, "address"), location = need(in, "location"), type = need(in, "type");
        double area = number(in, "area");
        rate(type);
        zoneFactor(location);
        for (Property other : db.properties.values()) {
            if (!other.propertyId.equals(ownIdToIgnore) && clean(other.address).equals(clean(address)))
                throw error("Duplicate property: this address is already registered");
        }
        // Change the object only after every check has passed
        p.address = address; p.location = location; p.type = type; p.area = area;
    }

    // ---------- FR4: Tax Calculation ----------
    static double rate(String type) { // rupees per square foot per year
        if (type.equals("Residential")) return 10;
        if (type.equals("Commercial")) return 25;
        if (type.equals("Industrial")) return 18;
        throw error("Tax rate not available for property type: " + type);
    }

    static double zoneFactor(String location) {
        if (location.equals("Urban")) return 1.2;
        if (location.equals("Semi-Urban")) return 1.0;
        if (location.equals("Rural")) return 0.8;
        throw error("Invalid location");
    }

    static double calculate(Property p) {
        return round(p.area * rate(p.type) * zoneFactor(p.location));
    }

    String calculateTax(User me, Map<String, String> in) {
        Property p = findProperty(me, need(in, "propertyId"));
        return "Annual tax for " + p.propertyId + " = " + p.area + " sq.ft x Rs." + rate(p.type)
                + " x " + zoneFactor(p.location) + " (zone factor) = Rs." + calculate(p);
    }

    // ---------- FR5: Bill Generation (officer) ----------
    String generateBill(User me, Map<String, String> in) {
        officerOnly(me);
        Property p = findProperty(me, need(in, "propertyId"));
        String year = need(in, "year");
        if (!year.matches("\\d{4}-\\d{2}")) throw error("Financial year must look like 2026-27");
        for (Bill b : db.bills.values())
            if (b.propertyId.equals(p.propertyId) && b.year.equals(year))
                throw error("Bill already exists for this year: " + b.billId);

        Bill b = new Bill();
        b.dueDate = in.getOrDefault("dueDate", "").isEmpty() ? LocalDate.now().plusDays(30) : date(in, "dueDate");
        b.billId = "B" + db.nextBill++;
        b.propertyId = p.propertyId;
        b.year = year;
        b.taxAmount = calculate(p);
        b.generatedOn = LocalDate.now();
        b.status = "UNPAID";
        db.bills.put(b.billId, b);
        notifyUser(p.ownerId, "Tax bill " + b.billId + " of Rs." + b.taxAmount + " generated. Due date: " + b.dueDate);
        save();
        return "Bill " + b.billId + " generated. Amount: Rs." + b.taxAmount + ", due date: " + b.dueDate;
    }

    // ---------- FR8: Penalty and Arrears ----------
    static double penalty(Bill b) {
        if (b.status.equals("PAID")) return 0;
        long daysLate = ChronoUnit.DAYS.between(b.dueDate, LocalDate.now());
        if (daysLate <= 0) return 0;
        long monthsLate = (daysLate + 29) / 30;
        return round(b.taxAmount * PENALTY_PER_MONTH * monthsLate);
    }

    List<Map<String, Object>> bills(User me) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Bill b : db.bills.values())
            if (canSee(me, db.properties.get(b.propertyId))) rows.add(billRow(b));
        if (rows.isEmpty()) throw error("No bills found");
        return rows;
    }

    List<Map<String, Object>> arrears(User me) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Bill b : db.bills.values())
            if (isOverdue(b) && canSee(me, db.properties.get(b.propertyId))) rows.add(billRow(b));
        if (rows.isEmpty()) throw error("No overdue bills found");
        return rows;
    }

    private static boolean isOverdue(Bill b) {
        return b.status.equals("UNPAID") && b.dueDate.isBefore(LocalDate.now());
    }

    // ---------- FR6: Online Payment (simulated gateway) ----------
    String pay(User me, Map<String, String> in) {
        if (isOfficer(me)) throw error("Only property owners can pay bills");
        Bill b = db.bills.get(need(in, "billId"));
        if (b == null || !canSee(me, db.properties.get(b.propertyId))) throw error("Invalid bill ID");
        if (b.status.equals("PAID")) throw error("This bill is already paid");
        if (b.status.equals("PENDING")) throw error("A payment for this bill is waiting for verification");
        String method = need(in, "method");
        double amount = number(in, "amount");
        double total = round(b.taxAmount + penalty(b));
        if (Math.abs(amount - total) > 0.001) throw error("Payment failed: amount must be exactly Rs." + total);
        if ("yes".equals(in.get("fail"))) throw error("Payment gateway error (simulated). No money was taken.");

        Payment t = new Payment();
        t.transactionId = "TXN" + db.nextTransaction++;
        t.billId = b.billId;
        t.method = method;
        t.amount = amount;
        t.penalty = penalty(b);
        t.paidOn = LocalDate.now();
        t.status = "PENDING";
        db.payments.put(t.transactionId, t);
        b.status = "PENDING";
        save();
        return "Payment received. Transaction ID: " + t.transactionId + ". Now verify it to get your receipt.";
    }

    // ---------- FR7: Payment Verification ----------
    String verify(User me, Map<String, String> in) {
        Payment t = db.payments.get(need(in, "transactionId"));
        if (t == null) throw error("Invalid transaction ID");
        Bill b = db.bills.get(t.billId);
        Property p = db.properties.get(b.propertyId);
        if (!canSee(me, p)) throw error("Invalid transaction ID");
        if (Math.abs(number(in, "amount") - t.amount) > 0.001) throw error("Verification failed: amount does not match");

        if (t.status.equals("PENDING")) {
            t.status = "VERIFIED";
            b.status = "PAID";
            b.penaltyPaid = t.penalty;
            notifyUser(p.ownerId, "Payment of Rs." + t.amount + " for bill " + b.billId + " verified.");
            save();
        }
        return "----- PAYMENT RECEIPT -----\nTransaction ID : " + t.transactionId + "\nBill ID        : " + b.billId
                + "\nProperty ID    : " + p.propertyId + "\nOwner          : " + db.users.get(p.ownerId).name
                + "\nAmount paid    : Rs." + t.amount + " (penalty Rs." + t.penalty + ")\nMethod         : " + t.method
                + "\nPaid on        : " + t.paidOn + "\nStatus         : VERIFIED";
    }

    // ---------- FR9: Search ----------
    List<Map<String, Object>> search(User me, String query) {
        String q = query.trim().toLowerCase();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Property p : db.properties.values()) {
            if (!canSee(me, p)) continue; // owners only see their own records
            String text = (p.propertyId + "|" + db.users.get(p.ownerId).name + "|" + p.address).toLowerCase();
            if (text.contains(q)) rows.add(propertyRow(p));
        }
        if (rows.isEmpty()) throw error("No matching record found");
        return rows;
    }

    // ---------- FR10: Notifications ----------
    private void notifyUser(String userId, String message) {
        User u = db.users.get(userId);
        Notification n = new Notification();
        n.userId = userId;
        n.message = message;
        n.date = LocalDate.now();
        db.notifications.add(n);
        // A real system would call an SMS/email service here. We only print it.
        System.out.println("[SIMULATED SMS/EMAIL to " + u.phone + " / " + u.email + "] " + message);
    }

    String sendReminders(User me) {
        officerOnly(me);
        int count = 0;
        for (Bill b : db.bills.values()) {
            if (!b.status.equals("UNPAID")) continue;
            String kind = isOverdue(b) ? "OVERDUE" : "Reminder";
            notifyUser(db.properties.get(b.propertyId).ownerId, kind + ": bill " + b.billId + ", Rs."
                    + round(b.taxAmount + penalty(b)) + ", due date " + b.dueDate);
            count++;
        }
        if (count == 0) throw error("There are no unpaid bills");
        save();
        return count + " reminder(s) sent (simulated)";
    }

    List<Map<String, Object>> notifications(User me) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Notification n : db.notifications)
            if (n.userId.equals(me.userId)) rows.add(0, row("Date", n.date, "Message", n.message));
        if (rows.isEmpty()) throw error("No notifications yet");
        return rows;
    }

    // ---------- FR11: Reports (officer) ----------
    List<Map<String, Object>> report(User me, Map<String, String> in) {
        officerOnly(me);
        String type = need(in, "type");
        LocalDate from = date(in, "from"), to = date(in, "to");
        if (from.isAfter(to)) throw error("Invalid date range: 'from' is after 'to'");

        List<Map<String, Object>> rows = new ArrayList<>();
        double total = 0;
        if (type.equals("properties")) {          // by registration date
            for (Property p : db.properties.values())
                if (within(p.registeredOn, from, to)) rows.add(propertyRow(p));
        } else if (type.equals("payments")) {     // by payment date, all statuses
            for (Payment t : db.payments.values())
                if (within(t.paidOn, from, to))
                    rows.add(row("Transaction", t.transactionId, "Bill", t.billId, "Amount", t.amount,
                            "Method", t.method, "Date", t.paidOn, "Status", t.status));
        } else if (type.equals("collection")) {   // verified money only
            for (Payment t : db.payments.values())
                if (t.status.equals("VERIFIED") && within(t.paidOn, from, to)) {
                    total += t.amount;
                    rows.add(row("Transaction", t.transactionId, "Bill", t.billId, "Date", t.paidOn, "Amount", t.amount));
                }
            if (!rows.isEmpty()) rows.add(row("Transaction", "TOTAL", "Bill", "", "Date", "", "Amount", round(total)));
        } else if (type.equals("arrears")) {      // overdue bills by due date
            for (Bill b : db.bills.values())
                if (isOverdue(b) && within(b.dueDate, from, to)) rows.add(billRow(b));
        } else {
            throw error("Unknown report type");
        }
        if (rows.isEmpty()) throw error("No data available for this report and date range");
        return rows;
    }

    // ---------- Helper methods ----------
    private Map<String, Object> propertyRow(Property p) {
        double due = 0;
        int count = 0;
        boolean pending = false;
        for (Bill b : db.bills.values()) {
            if (!b.propertyId.equals(p.propertyId)) continue;
            count++;
            if (!b.status.equals("PAID")) due += b.taxAmount + penalty(b);
            if (b.status.equals("PENDING")) pending = true;
        }
        String status = count == 0 ? "No bill yet" : pending ? "Verification pending" : due > 0 ? "Due" : "Paid";
        return row("Property ID", p.propertyId, "Owner", db.users.get(p.ownerId).name, "Address", p.address,
                "Location", p.location, "Type", p.type, "Area", p.area, "Annual Tax", calculate(p),
                "Outstanding", round(due), "Payment Status", status);
    }

    private Map<String, Object> billRow(Bill b) {
        double total = b.status.equals("PAID") ? 0 : round(b.taxAmount + penalty(b));
        return row("Bill ID", b.billId, "Property ID", b.propertyId, "Year", b.year, "Tax", b.taxAmount,
                "Penalty", b.status.equals("PAID") ? b.penaltyPaid : penalty(b), "To Pay", total,
                "Due Date", b.dueDate, "Status", isOverdue(b) ? "OVERDUE" : b.status);
    }

    private static Map<String, Object> row(Object... pairs) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) m.put((String) pairs[i], pairs[i + 1]);
        return m;
    }

    private Property findProperty(User me, String id) {
        Property p = db.properties.get(id);
        if (p == null) throw error("Property not found");
        if (!canSee(me, p)) throw error("Unauthorized access");
        return p;
    }

    private static boolean isOfficer(User u) { return u.role.equals("OFFICER"); }
    private static boolean canSee(User u, Property p) { return isOfficer(u) || p.ownerId.equals(u.userId); }
    private static void officerOnly(User u) { if (!isOfficer(u)) throw error("Unauthorized: officers only"); }
    private static boolean within(LocalDate d, LocalDate from, LocalDate to) { return !d.isBefore(from) && !d.isAfter(to); }
    private static double round(double v) { return Math.round(v * 100) / 100.0; }
    private static String clean(String s) { return s.toLowerCase().replaceAll("[^\\p{L}\\p{N}]", ""); }
    static IllegalArgumentException error(String m) { return new IllegalArgumentException(m); }

    private static String need(Map<String, String> in, String key) {
        String v = in.getOrDefault(key, "").trim();
        if (v.isEmpty()) throw error("Missing information: " + key);
        return v;
    }

    private static double number(Map<String, String> in, String key) {
        try {
            double v = Double.parseDouble(need(in, key));
            if (v > 0 && !Double.isInfinite(v)) return v;
        } catch (NumberFormatException e) { /* handled below */ }
        throw error(key + " must be a positive number");
    }

    private static LocalDate date(Map<String, String> in, String key) {
        try { return LocalDate.parse(need(in, key)); }
        catch (java.time.format.DateTimeParseException e) { throw error("Invalid date: " + key); }
    }

    private static String hash(String password, String salt) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest((salt + password).getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(bytes);
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    private static Database load() {
        if (!new File(FILE).exists()) return new Database();
        try (ObjectInputStream in = new ObjectInputStream(new FileInputStream(FILE))) {
            return (Database) in.readObject();
        } catch (Exception e) {
            throw new RuntimeException("Could not read " + FILE + ". Delete it to start fresh.", e);
        }
    }

    private void save() {
        try (ObjectOutputStream out = new ObjectOutputStream(new FileOutputStream(FILE))) {
            out.writeObject(db);
        } catch (IOException e) { throw new RuntimeException("Could not save data", e); }
    }
}
