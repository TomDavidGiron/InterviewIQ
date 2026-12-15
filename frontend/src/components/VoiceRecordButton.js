import React, { useEffect, useRef, useState } from "react";
import { Button, CircularProgress } from "@mui/material";
import { transcribeAudio } from "../api/interviewApi";
import { hasSpeech, startLevelMeter } from "../utils/speechDetector";

const MAX_SECONDS = 180;

// Formats the browser can record that the backend accepts, in order of preference
const MIME_TYPES = ["audio/webm;codecs=opus", "audio/webm", "audio/ogg;codecs=opus", "audio/mp4"];

export function isVoiceInputSupported() {
  return typeof window !== "undefined"
    && typeof window.MediaRecorder !== "undefined"
    && !!navigator.mediaDevices?.getUserMedia;
}

function pickMimeType() {
  return MIME_TYPES.find(type => window.MediaRecorder.isTypeSupported(type)) || "";
}

function formatTime(seconds) {
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, "0")}`;
}

/**
 * Records a spoken answer, sends it for transcription and hands the text to onTranscript.
 * States: idle -> recording -> transcribing -> idle.
 */
export default function VoiceRecordButton({ disabled, onTranscript, onError, onBusyChange }) {
  const [state, setState] = useState("idle");
  const [seconds, setSeconds] = useState(0);
  const [level, setLevel] = useState(0);
  const recorderRef = useRef(null);
  const streamRef = useRef(null);
  const timerRef = useRef(null);
  const meterRef = useRef(null);
  // A transcript that arrives after the user moved on must not land in the next question's answer
  const activeRef = useRef(true);

  useEffect(() => {
    onBusyChange?.(state !== "idle");
  }, [state, onBusyChange]);

  const releaseMicrophone = () => {
    clearInterval(timerRef.current);
    meterRef.current?.stop();
    meterRef.current = null;
    streamRef.current?.getTracks().forEach(track => track.stop());
    streamRef.current = null;
  };

  // Leaving the question (or the page) mid-recording stops the microphone and drops the recording
  useEffect(() => () => {
    activeRef.current = false;
    onBusyChange?.(false);
    const recorder = recorderRef.current;
    if (recorder && recorder.state !== "inactive") {
      recorder.onstop = null;
      recorder.stop();
    }
    releaseMicrophone();
  }, []);

  const sendForTranscription = async (blob, durationMs) => {
    setState("transcribing");
    try {
      const text = await transcribeAudio(blob, durationMs);
      if (!activeRef.current) return;
      if (text && text.trim()) {
        onTranscript(text.trim());
      } else {
        onError("Didn't catch anything. Try again a bit closer to the microphone.");
      }
    } catch (err) {
      if (!activeRef.current) return;
      onError(err.response?.data?.error || "Could not transcribe the recording. Please try again.");
    } finally {
      if (activeRef.current) setState("idle");
    }
  };

  const startRecording = async () => {
    onError("");
    let stream;
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: true });
    } catch {
      onError("Microphone access was blocked. Allow it in the browser's address bar and try again.");
      return;
    }

    const mimeType = pickMimeType();
    const recorder = new MediaRecorder(stream, mimeType ? { mimeType } : undefined);
    const chunks = [];
    recorder.ondataavailable = e => { if (e.data.size > 0) chunks.push(e.data); };
    recorder.onstop = () => {
      const meter = meterRef.current;
      const durationMs = Date.now() - startedAt;
      releaseMicrophone();
      const blob = new Blob(chunks, { type: recorder.mimeType || mimeType || "audio/webm" });
      if (blob.size === 0) {
        setState("idle");
        onError("The recording was empty. Please try again.");
        return;
      }
      // Silence is never sent: the model would invent text for it, and it would cost a transcription
      if (meter && !hasSpeech(meter.levels, durationMs)) {
        setState("idle");
        onError("No speech detected. Try again a bit closer to the microphone.");
        return;
      }
      sendForTranscription(blob, durationMs);
    };

    streamRef.current = stream;
    recorderRef.current = recorder;
    // Without Web Audio (very old browsers) the meter is null and the recording is sent unchecked
    meterRef.current = startLevelMeter(stream, setLevel);
    const startedAt = Date.now();
    recorder.start();
    setSeconds(0);
    setLevel(0);
    setState("recording");
    timerRef.current = setInterval(() => {
      const elapsed = Math.floor((Date.now() - startedAt) / 1000);
      setSeconds(elapsed);
      if (elapsed >= MAX_SECONDS && recorder.state === "recording") {
        recorder.stop();
      }
    }, 500);
  };

  const stopRecording = () => {
    if (recorderRef.current?.state === "recording") {
      recorderRef.current.stop();
    }
  };

  if (state === "transcribing") {
    return (
      <Button variant="outlined" disabled sx={{ borderColor: "#333" }}>
        <CircularProgress size={16} sx={{ mr: 1 }} color="inherit" /> Transcribing…
      </Button>
    );
  }

  if (state === "recording") {
    return (
      <Button variant="contained" onClick={stopRecording}
        sx={{ background: "#ff4d6a", "&:hover": { background: "#ff6b83" }, fontFamily: "monospace",
          position: "relative", overflow: "hidden" }}>
        ■ Stop {formatTime(seconds)}
        {/* Live microphone level, so the user can see they are being heard */}
        <span style={{
          position: "absolute", left: 0, bottom: 0, height: 3, background: "#fff",
          width: `${Math.min(100, Math.round(level * 400))}%`, transition: "width 100ms linear"
        }} />
      </Button>
    );
  }

  return (
    <Button variant="outlined" onClick={startRecording} disabled={disabled}
      title="Record your answer; the text is added to the answer box so you can edit it"
      sx={{ color: "text.secondary", borderColor: "#333" }}>
      🎤 Record
    </Button>
  );
}
