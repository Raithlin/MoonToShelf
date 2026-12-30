# frozen_string_literal: true

require "minitest/autorun"
require_relative "../lib/moon_goodreads"

class PositionTest < Minitest::Test
  PAYLOAD = "1703471974608*35@2#20432:73.2%"

  def test_extracts_position_without_interpreting_identity_as_event_time
    result = MoonGoodreads::Position.parse(PAYLOAD)
    assert_equal "1703471974608", result.file_id
    assert_equal "35", result.position
    assert_equal "2", result.chapter
    assert_equal "20432", result.scroll
    assert_equal "73.2", result.percentage.to_s("F")
    refute_respond_to result, :read_at
    refute_respond_to result, :finished?
  end

  def test_zero_is_valid_progress_not_a_start_decision
    result = MoonGoodreads::Position.parse("1703471974608*0@0#0:0.0%")
    assert_equal 0, result.percentage
    refute_respond_to result, :started?
  end

  def test_one_hundred_is_valid_progress_not_a_completion_decision
    result = MoonGoodreads::Position.parse("1703471974608*52@0#9486:100%")
    assert_equal 100, result.percentage
    refute_respond_to result, :finished?
  end

  def test_rejects_unknown_formats
    ["", "@MRP", "garbage", "1*2@3#4:50", "1*2@3#4:NaN%",
     "1*2@3#4:Infinity%", "1*2@3#4:-1%", "1*2@3#4:100.1%",
     "1*2@3#4:101%", "1*2@3#4:50%junk", "1*2@3#4:50%\n",
     "x*2@3#4:50%", "1*x@3#4:50%", "1*2@x#4:50%",
     "1*2@3#x:50%", "1*2@3#4:50%\x00"].each do |payload|
      assert_raises(ArgumentError) { MoonGoodreads::Position.parse(payload) }
    end
  end

  def test_rejects_invalid_encoding_without_echoing_contents
    error = assert_raises(ArgumentError) do
      MoonGoodreads::Position.parse("private book\xff".b)
    end
    refute_includes error.message, "private book"
  end

  def test_rejects_non_strings
    [nil, 73.2, {}].each do |payload|
      assert_raises(ArgumentError) { MoonGoodreads::Position.parse(payload) }
    end
  end

  def test_rejects_oversized_input
    assert_raises(ArgumentError) { MoonGoodreads::Position.parse("1" * 4097) }
  end

  def test_does_not_retain_mutable_input
    input = PAYLOAD.dup
    result = MoonGoodreads::Position.parse(input)
    input.replace("changed")
    assert_equal "35", result.position
    assert result.frozen?
    assert result.file_id.frozen?
  end
end
