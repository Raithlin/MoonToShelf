# frozen_string_literal: true

require "bigdecimal"

module MoonGoodreads
  # Observations only: file_id is not a reading timestamp, and progress is not status.
  class Position < Data.define(:file_id, :position, :chapter, :scroll, :percentage)
    MAX_BYTES = 4096
    FORMAT = /\A([0-9]+)\*([0-9]+)@([0-9]+)#([0-9]+):([0-9]+(?:\.[0-9]+)?)%\z/

    def self.parse(payload)
      invalid = -> { raise ArgumentError, "Unsupported Moon+ position payload" }
      invalid.call unless payload.is_a?(String) && payload.bytesize <= MAX_BYTES
      text = payload.dup.force_encoding(Encoding::UTF_8)
      invalid.call unless text.valid_encoding?
      match = FORMAT.match(text)
      invalid.call unless match
      file_id, position, chapter, scroll, percent = match.captures
      percentage = BigDecimal(percent)
      invalid.call unless percentage.between?(0, 100)

      new(file_id: file_id.freeze, position: position.freeze,
          chapter: chapter.freeze, scroll: scroll.freeze, percentage: percentage)
    end
  end
end
