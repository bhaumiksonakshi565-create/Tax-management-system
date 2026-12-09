# Property Tax Management System (Mini Project Prototype)

Backend: Java (built-in HTTP server, no libraries). Frontend: HTML, CSS, JavaScript.
Data is saved in a file called `data.db`.

## How to run
1. Install JDK 11 or newer. Check with `javac -version`.
2. Unzip the project.
3. Windows: double-click `run.bat`. Mac/Linux: `sh run.sh`.
4. Open http://localhost:8080
5. Stop with Ctrl+C. Delete `data.db` (while stopped) to start fresh.
6. https://tax-management-system-r8gk.onrender.com/
## Demo steps
1. Register an owner: user ID `ravi`, any password of 6+ characters.
2. Register an officer: choose Tax Officer, staff code `STAFF123`.
3. Log in as ravi. Register a property: Residential, Urban, 1000 sq.ft. ID is P1001. Log out.
4. Log in as officer. Tax & Bills: calculate tax (Rs.12000), generate a bill for P1001.
   Pick a due date about 45 days in the past to demonstrate penalty (Rs.480). Log out.
5. Log in as ravi. Show arrears. Pay bill B5001 with the exact "To Pay" amount (Rs.12480).
6. Verify using the transaction ID (TXN9001) and amount. A receipt appears.
7. Try Search and Notifications. Log in as officer for Reports.

## Requirements coverage
All 11 have a basic working version. "Simulated" means no real outside service is used.

| FR | Requirement | What is implemented |
|----|-------------|---------------------|
| 1 | Registration and login | Owner/officer roles, hashed passwords, duplicate and missing checks |
| 2 | Property registration | Unique ID, duplicate address check |
| 3 | Manage property | View and update with access control |
| 4 | Tax calculation | area x type rate x zone factor (rates fixed in code) |
| 5 | Bill generation | Bill ID, amount, due date, one bill per year |
| 6 | Online payment | Simulated gateway; full payment only |
| 7 | Payment verification | Checks transaction and amount, updates status, shows receipt |
| 8 | Arrears and penalty | 2% of tax for each 30 days (or part) late |
| 9 | Search | By property ID, owner name, address |
| 10 | Notification | In-app list; SMS/email simulated (printed in console) |
| 11 | Reports | Registration, collection, payments, arrears with date range |

## Project structure
- `src/Server.java` : web server and request routing
- `src/TaxService.java` : business logic, grouped by requirement
- `src/Models.java` : data classes
- `web/index.html` : user interface

## Limitations (good for the "Future Scope" section of your report)
- No real payment gateway, SMS or email.
- File storage instead of a database such as MySQL.
- No HTTPS, password reset or session expiry; runs on your own computer only.
- The staff code is fixed in the program.
- Reminders are sent by an officer's button click, not on a schedule.
