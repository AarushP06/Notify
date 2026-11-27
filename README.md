# Notify

Notify (Notification of Obituary & Transfer of Information) helps Sun Life Financial
find pension clients who may have died. It collects obituary data, matches it to client
profiles, lets employees investigate possible matches, and passes confirmed deaths on
to the transfer process..

This is a team project for the External Client Project course (420-N53-LA) at
Champlain College Saint-Lambert, August 2026 to May 2027. Client: Sun Life Financial.

## Status

Early stage. The analysis and design are done in Milestone 2 (use cases, C4 diagrams,
domain model, UI design in Figma). Implementation follows the sprint plan: the MVP
covers Sprints 1 to 3, and Sprints 4 to 5 are for the remaining work and debugging.

## What it does

- Searches and processes obituary records
- Matches obituaries to client profiles and flags possible matches for review
- Lets employees run a death investigation and record the result
- Transfers confirmed death information
- Manages user accounts (signed in through Auth0)
- Shows a dashboard of the work in progress (View Dashboard, UC-15)

## Architecture (planned)

Web application (front end), application server (back end) and a database, organised
around Domain-Driven Design with seven bounded contexts. Diagrams use the C4 model.
Design documents and diagrams will be added under `/docs`.

## Team (Team 1)

- Aarush Patel
- Ryan Liautaud
- Noah Bouffard
- Adam Benikhlef
- Nathan Toko

Supervisor: Patrice Liautaud

## Repository layout

- `/docs`: milestone documents and diagrams (to add)
- `/src`: source code (to add)

## Getting started

Setup instructions will be added once the first sprint produces code. son
