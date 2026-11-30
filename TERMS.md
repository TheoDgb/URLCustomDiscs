# URLCustomDiscs API: terms of use

These terms apply to the URLCustomDiscs API (`https://ucd.theodgb.dev`), run by TheoDgb (the author of URLCustomDiscs) and used by the plugin in API mode
(the default). They do not apply to self-hosted mode, where nothing goes through the API.
By using API mode, the server admin accepts them.

## The service

The API converts the audio of your discs and hosts your server's resource packs (Java and Bedrock) so your
players can download them. It is free within the limits shown by `/customdisc premium`; a Premium membership
on Ko-fi raises them. It is run by one person, on a best-effort basis: there is no guaranteed uptime, and
limits or features may change.

## Your content

- You are responsible for the audio you send or link. Only use music you have the right to use: your own,
  licensed, or allowed by its author.
- No illegal content, and nothing meant to harm players or the service (malware, attempts to reach other
  servers through links, flooding the queue).
- Packs are stored at addresses that are not listed anywhere, but anyone who has the address of a pack can
  download it, as with any server resource pack.

## Takedown requests

If a disc hosted by the API uses your work without permission, contact the author on the
[URLCustomDiscs Discord](https://discord.com/invite/tdWztKWzcm), or through https://github.com/TheoDgb if you do not use Discord, with: the work
concerned, why you hold its rights, and the address of the pack or the name of the disc and server. Valid requests are handled quickly: the audio is removed from the packs, and a
server that keeps uploading infringing content may lose access to the API.

## Data

| What | Why | Kept |
|---|---|---|
| Your server's token (stored as a hash) and a random public id | To recognize your server | As long as the server uses the API |
| The disc list and the packs (with the audio) | To build and host the packs | Replaced at each change; deleted with the server |
| For Premium: the e-mail of the Ko-fi account and the payments | To link the membership to your server | As long as needed for the membership and accounting |
| IP addresses | Rate limits (in memory), and the registration line of the API logs | Memory: one hour. Logs: until the system rotates them |

Nothing about your players is collected. A server that makes no request to the API for 90 days is deleted with
its packs, unless it has a running Premium membership. `DELETE /v3/servers/me` (see the API documentation)
deletes a server and its packs at any time.

## Premium

Premium is a monthly Ko-fi membership for one server. Cancelling stops the renewals; Premium lasts until the
end of the paid period, then the free limits apply again and nothing is deleted. Refunds follow the terms
shown on the Ko-fi page. Premium does not include permission for commercial use of the plugin
(see [LICENSE.md](LICENSE.md)).

## Changes and end of service

These terms may change; the current version is always in this file. If the API ever shuts down for good,
it will be announced in advance on the project page, and running memberships will be refunded for the
current month.

## Liability

The service is provided as is. As far as the law allows, the author is not liable for lost discs, downtime or
any damage resulting from the use of the API.
