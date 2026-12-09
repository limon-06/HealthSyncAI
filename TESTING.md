# Chat Agent testing

## Automated checks

Run from the project folder:

```powershell
mvn test
```

The suite covers the food catalog, portions and aliases, food teaching, local intent parsing, safe goal limits, account isolation, and the real HTTP chat and logging endpoints. The HTTP tests use temporary storage and do not load the external exercise catalog.

## Manual browser check

1. Start the server with `mvn compile exec:java` and sign in.
2. Open the floating HealthSync AI chat and send:
   `I ate 2 plates rice with chicken, drank 3 glasses of water, did 10 pushups and slept 7 hours`
   Verify that food, water, workout and sleep are logged immediately, each result has an Undo button, and the food response includes today's calorie total. Undo each item and confirm the current page refreshes.
3. Send `I had 3 eggs and a banana`, `200g chicken`, and `dui plate bhat`; verify each food and portion is recognized.
4. Send `set my calorie goal to 2500`; verify the goal changes. Click Undo and verify it returns to its previous value. Try `set calorie goal to 50`; it should be rejected without changing the goal.
5. Ask `What should my calorie goal be?` and `How many calories today?`; both should answer without creating entries.
6. Send `I drank 3 glasses of water and set my water goal to 12`; verify both changes occur and can be undone separately.
7. Send `I ate dragonfruit`; verify the chat asks you to teach the food. Teach it with `biriyani 1 plate 450 kcal protein 20 carbs 55 fat 18`, then eat biriyani and verify the saved estimate is used.
8. Sign in as a second account and eat biriyani. Verify the second account uses the built-in estimate, not the first account's taught value.
9. Send `hello` and `/help`. Neither should create a health log. The automated HTTP test also checks an empty and a missing message field.
