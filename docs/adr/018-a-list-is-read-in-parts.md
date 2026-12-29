# ADR-018: a list is read in parts

## Status
Accepted (0.10.0).

## Context
The lists of the services answered with everything the organisation has. Measured on the platform with incidents: 1,000 take 0.1 s and
2.2 MB; from about 4,700 on, the answer passes the 10 MB an HTTP client of Micronaut accepts, and the gateway says that the service is
down (502). Twenty lists grow with use and have no ceiling. Eleven others have one and cut without saying so. Most have no order: MongoDB
gives the oldest first, so a ceiling alone would hide what is new. Each one also reads the audit trail of every item, to throw it away.

## Decision
1. A list has a ceiling: 100 items unless `limit` asks for another number, and never more than 500.
2. The body stays the array it was. The address of the next part comes in the `Link` header (RFC 8288), `rel="next"`; without it there is
   no more. The answer never says how many there are in all: counting costs one more query each time, and nobody asked for the number.
3. The next part starts after the last item of this one (a cursor), not at a number of items to skip. What is created while someone reads
   does not push an item to the next part, so nothing is repeated or left out, and the last part costs the same as the first.
4. The order is one field that never changes and then the id, newest first unless the list says otherwise, and it has an index.
5. The list does not read what it does not show, starting with the audit trail. What only a detail needs (comments, the text of an
   article) is left to the detail.
6. The cursor holds the value and the id of an item the caller already received, and nothing else. The organisation always comes from the
   request, never from the cursor, so a cursor taken from another organisation shows nothing of it.

## Consequences
- A caller that expects everything in one answer now receives the first 100. It has to follow the `Link` header.
- A list that belongs to the configuration of an organisation (policies, plans, rules) stays whole: other services judge over all of it.
- An order that changes while someone reads, such as the priority, cannot be the order of a list.
- The new index is created at startup over what is already stored. MongoDB keeps answering reads and writes meanwhile.
