import java.io.Serializable;
import java.time.LocalDate;
import java.util.*;

/* Simple data classes. "Serializable" lets us save them to a file. */

class User implements Serializable {
    String userId, name, passwordHash, salt, phone, email, role; // role: OWNER or OFFICER
}

class Property implements Serializable {
    String propertyId, ownerId, address, location, type;
    double area; // in square feet
    LocalDate registeredOn;
}

class Bill implements Serializable {
    String billId, propertyId, year;
    double taxAmount, penaltyPaid;
    LocalDate generatedOn, dueDate;
    String status; // UNPAID, PENDING (waiting for verification), PAID
}

class Payment implements Serializable {
    String transactionId, billId, method, status; // PENDING or VERIFIED
    double amount, penalty;
    LocalDate paidOn;
}

class Notification implements Serializable {
    String userId, message;
    LocalDate date;
}

/* Our "database": everything is kept in memory and saved to data.db */
class Database implements Serializable {
    Map<String, User> users = new LinkedHashMap<>();
    Map<String, Property> properties = new LinkedHashMap<>();
    Map<String, Bill> bills = new LinkedHashMap<>();
    Map<String, Payment> payments = new LinkedHashMap<>();
    List<Notification> notifications = new ArrayList<>();
    int nextProperty = 1001, nextBill = 5001, nextTransaction = 9001;
}
