use std::env;
use std::fs;
use std::io::{self, Read, Write};
use std::process::ExitCode;

use tinyasr::{Event, Files, Models, Options, Session, Transcription, Word};

const SAMPLE_RATE: u32 = 16_000;

struct Args {
    model: String,
    vad: String,
    langs: Vec<String>,
    beam: usize,
    threads: usize,
    file: Option<String>,
    partial: bool,
    low_cpu: bool,
}

fn usage() -> ! {
    eprintln!(
        "usage: tinyasr-cli --model model.tzf --vad silero_vad.onnx [--langs ru,en] [--beam N] [--threads N]\n\
         \x20                    [--partial] [--low-cpu] [--file audio.wav]\n\
         \n\
         Without --file: reads raw mono s16le 16 kHz PCM from stdin and prints finalized sentences.\n\
         With --file: transcribes a 16 kHz mono 16-bit WAV file."
    );
    std::process::exit(2)
}

fn parse() -> Args {
    let mut model = None;
    let mut vad = None;
    let mut langs = Vec::new();
    let mut beam = tinyasr::DEFAULT_BEAM;
    let mut threads = 1usize;
    let mut file = None;
    let mut partial = false;
    let mut low_cpu = false;
    let mut it = env::args().skip(1);
    while let Some(a) = it.next() {
        let mut val = |name: &str| it.next().unwrap_or_else(|| {
            eprintln!("missing value for {name}");
            usage()
        });
        match a.as_str() {
            "--model" | "-m" => model = Some(val("--model")),
            "--vad" => vad = Some(val("--vad")),
            "--langs" | "-l" => {
                langs = val("--langs").split(',').map(|s| s.trim().to_string()).filter(|s| !s.is_empty()).collect()
            }
            "--beam" => beam = val("--beam").parse().unwrap_or_else(|_| usage()),
            "--threads" | "-t" => threads = val("--threads").parse().unwrap_or_else(|_| usage()),
            "--file" | "-f" => file = Some(val("--file")),
            "--partial" => partial = true,
            "--low-cpu" => low_cpu = true,
            "-h" | "--help" => usage(),
            other => {
                eprintln!("unknown argument: {other}");
                usage()
            }
        }
    }
    let Some(model) = model else { usage() };
    let Some(vad) = vad else { usage() };
    Args { model, vad, langs, beam, threads, file, partial, low_cpu }
}

fn decode_pcm16(bytes: &[u8]) -> Vec<f32> {
    bytes.chunks_exact(2).map(|c| i16::from_le_bytes([c[0], c[1]]) as f32 / 32768.0).collect()
}

fn join_words(words: &[Word]) -> String {
    let mut out = String::new();
    for w in words {
        if !w.join && !out.is_empty() {
            out.push(' ');
        }
        out.push_str(&w.text);
    }
    out
}

fn handle(events: Vec<Event>, partial: bool) -> io::Result<()> {
    for e in events {
        match e {
            Event::Commit(words) | Event::Replace(words) => {
                let text = join_words(&words);
                if !text.is_empty() {
                    println!("{text}");
                    io::stdout().flush()?;
                }
            }
            Event::Partial { open, tail } => {
                if partial {
                    let mut all = open;
                    all.extend(tail);
                    let text = join_words(&all);
                    eprint!("\r{text}\x1b[K");
                    io::stderr().flush()?;
                }
            }
            Event::Language(l) => eprintln!("[lang] {l}"),
            Event::Eou { .. } => {}
        }
    }
    Ok(())
}

fn read_wav(path: &str) -> Result<Vec<f32>, String> {
    let data = fs::read(path).map_err(|e| format!("cannot read {path}: {e}"))?;
    if data.len() < 12 || &data[0..4] != b"RIFF" || &data[8..12] != b"WAVE" {
        return Err("not a WAV file".into());
    }
    let mut pos = 12;
    let mut fmt_ok = false;
    while pos + 8 <= data.len() {
        let id = &data[pos..pos + 4];
        let len = u32::from_le_bytes(data[pos + 4..pos + 8].try_into().unwrap()) as usize;
        let body = pos + 8;
        let end = body.saturating_add(len).min(data.len());
        if id == b"fmt " && len >= 16 {
            let format = u16::from_le_bytes(data[body..body + 2].try_into().unwrap());
            let channels = u16::from_le_bytes(data[body + 2..body + 4].try_into().unwrap());
            let rate = u32::from_le_bytes(data[body + 4..body + 8].try_into().unwrap());
            let bits = u16::from_le_bytes(data[body + 14..body + 16].try_into().unwrap());
            if format != 1 || channels != 1 || rate != SAMPLE_RATE || bits != 16 {
                return Err(format!(
                    "unsupported WAV: format={format} channels={channels} rate={rate} bits={bits} (need PCM mono 16 kHz 16-bit)"
                ));
            }
            fmt_ok = true;
        } else if id == b"data" {
            if !fmt_ok {
                return Err("WAV data chunk before fmt chunk".into());
            }
            return Ok(decode_pcm16(&data[body..end]));
        }
        pos = body.saturating_add(len).saturating_add(len & 1);
    }
    Err("WAV has no data chunk".into())
}

fn main() -> ExitCode {
    let args = parse();
    let asr = match fs::read(&args.model) {
        Ok(b) => b,
        Err(e) => {
            eprintln!("cannot read model {}: {e}", args.model);
            return ExitCode::from(1);
        }
    };
    let vad = match fs::read(&args.vad) {
        Ok(b) => b,
        Err(e) => {
            eprintln!("cannot read VAD {}: {e}", args.vad);
            return ExitCode::from(1);
        }
    };
    let mut models = match Models::load(Files { asr: &asr, vad: &vad }) {
        Ok(m) => m,
        Err(e) => {
            eprintln!("model load failed: {e}");
            return ExitCode::from(1);
        }
    };
    if args.threads > 1 {
        models.set_threads(args.threads);
    }
    let langs: Vec<&str> = args.langs.iter().map(String::as_str).collect();

    if let Some(path) = &args.file {
        let audio = match read_wav(path) {
            Ok(a) => a,
            Err(e) => {
                eprintln!("{e}");
                return ExitCode::from(1);
            }
        };
        let mut tr = Transcription::new(&models, &audio, &langs, args.beam);
        for words in &mut tr {
            let text = join_words(&words);
            if !text.is_empty() {
                println!("{text}");
            }
        }
        return ExitCode::SUCCESS;
    }

    let mut opt = Options::default();
    opt.beam = args.beam;
    opt.low_cpu = args.low_cpu;
    if let Some(first) = langs.first() {
        opt.start_lang = first.to_string();
    }
    let mut session = Session::new(&models, &langs, opt);
    let chunk_ms = models.chunk_ms().max(20) as usize;
    let chunk_bytes = (SAMPLE_RATE as usize * chunk_ms / 1000) * 2;
    let stdin = io::stdin();
    let mut input = stdin.lock();
    let mut buf = vec![0u8; chunk_bytes];
    let mut pending: Vec<u8> = Vec::new();
    loop {
        let mut n = 0;
        while n < buf.len() {
            match input.read(&mut buf[n..]) {
                Ok(0) => break,
                Ok(k) => n += k,
                Err(e) if e.kind() == io::ErrorKind::Interrupted => continue,
                Err(e) => {
                    eprintln!("stdin read error: {e}");
                    return ExitCode::from(1);
                }
            }
        }
        if n == 0 {
            break;
        }
        pending.extend_from_slice(&buf[..n]);
        let usable = pending.len() / 2 * 2;
        let pcm = decode_pcm16(&pending[..usable]);
        pending.drain(..usable);
        let events = session.push(&pcm);
        if let Err(e) = handle(events, args.partial) {
            eprintln!("output error: {e}");
            return ExitCode::from(1);
        }
    }
    if !pending.is_empty() {
        let _ = handle(session.push(&decode_pcm16(&pending)), args.partial);
    }
    if let Err(e) = handle(session.finish(), args.partial) {
        eprintln!("output error: {e}");
        return ExitCode::from(1);
    }
    ExitCode::SUCCESS
}
