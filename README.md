# SOEN342-fuzzy-giggle

## Team Members
- Ethan Elkaim 403114328
- Zayden Kung’u 40311065
- Adrian Charbonneau 40310777

## Importing availabilities
Menu option 5 imports availabilities from a CSV file. A sample file is included. Use the following when asked for the path:
`sample-availabilities.csv`

## Database
`data/app.db` is created automatically on first run and is not tracked in git. The system starts fresh, with no patients, services, resources or professionals. Load initial data through the menu, for example by importing `sample-availabilities.csv` (option 5). To start from scratch, delete `data/app.db`.

## Assumption - User
We have assumed based on the specifications that only authorized clinic staff and professionals (physicians) have access to the system. Patients must go through clinic staff.
We also assume thta the person using the system is the person they say they are, since there is no authentication implemented.
