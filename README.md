# Moon Goodreads

Automatically maintained reading log and Goodreads import-file project,
using observations from Moon+ Reader Pro. You upload the generated file yourself;
no automated Goodreads authentication or publishing is planned.

**Currently a local investigation and parser scaffold, not a working exporter,
synchronisation service or Android app. Nothing is deployed.**

## Run the verified parser tests

Ruby >= 3.2 and Bundler:

```sh
bundle install
bundle exec rake test
```

The parser accepts only the numeric, plain-text `.po` shape represented by
the checked-in reference fixtures. Unknown data fails closed. It extracts
observations, not reading status, book editions or reading dates. Even 100%
does not mean finished. Device compatibility is not yet established.

See [the handover](docs/HANDOVER.md) for findings, scope and verification.
