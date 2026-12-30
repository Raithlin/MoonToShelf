# Moon Goodreads

Local investigation and parser scaffold for Moon+ Reader Pro → Goodreads.
**Not a working synchronisation service or Android app. Nothing is deployed.**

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
