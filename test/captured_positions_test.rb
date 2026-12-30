# frozen_string_literal: true

require "minitest/autorun"
require_relative "../lib/moon_goodreads"

class CapturedPositionsTest < Minitest::Test
  def test_parses_all_nine_upstream_captures
    paths = Dir[File.join(__dir__, "fixtures/readsync/*.po")].sort
    assert_equal 9, paths.length
    expected = %w[0.0 25.9 51.8 72.9 100.0 0.0 25.8 73.2 100.0]
    actual = paths.map do |path|
      result = MoonGoodreads::Position.parse(File.binread(path))
      assert_equal "1703471974608", result.file_id
      result.percentage.to_s("F")
    end
    assert_equal expected, actual
  end
end
