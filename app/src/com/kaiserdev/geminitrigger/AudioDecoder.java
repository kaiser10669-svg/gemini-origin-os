package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import java.io.*;
import java.nio.*;

/** Streaming decoder for recorder/call exports. Keep at most 18 seconds of PCM in memory. */
final class AudioDecoder {
    interface Segment { void accept(short[] samples, int length) throws Exception; }
    private final Segment sink;
    private final short[] buffer = new short[18 * 16000];
    private int size, phase, count;
    private double sum;

    private AudioDecoder(Segment sink) { this.sink = sink; }

    static void run(Context context, Uri uri, Segment sink) throws Exception {
        AudioDecoder d = new AudioDecoder(sink);
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        try {
            extractor.setDataSource(context,uri,null);
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                if (f.getString(MediaFormat.KEY_MIME).startsWith("audio/")) {
                    format = f;
                    extractor.selectTrack(i);
                    break;
                }
            }
            if (format == null) throw new IOException("Нет звуковой дорожки");
            String mime = format.getString(MediaFormat.KEY_MIME);
            if ("audio/raw".equals(mime)) {
                ByteBuffer data = ByteBuffer.allocateDirect(Math.max(262144,
                        Math.min(4*1024*1024, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE,0))));
                while (!Thread.currentThread().isInterrupted()) {
                    data.clear();
                    int bytes = extractor.readSampleData(data,0);
                    if (bytes < 0) break;
                    data.position(0).limit(bytes);
                    d.read(data,format);
                    if (!extractor.advance()) break;
                }
            } else {
                decoder = MediaCodec.createDecoderByType(mime);
                decoder.configure(format,null,null,0);
                decoder.start();
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                boolean end = false;
                int stalled = 0;
                while (!Thread.currentThread().isInterrupted()) {
                    if (!end) {
                        int id = decoder.dequeueInputBuffer(10000);
                        if (id >= 0) {
                            int bytes = extractor.readSampleData(decoder.getInputBuffer(id),0);
                            end = bytes < 0;
                            decoder.queueInputBuffer(id,0,Math.max(0,bytes),end ? 0 : extractor.getSampleTime(),
                                    end ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                            if (!end) extractor.advance();
                            stalled = 0;
                        }
                    }
                    int id = decoder.dequeueOutputBuffer(info,10000);
                    if (id >= 0) {
                        try {
                            if (info.size > 0) d.read(decoder.getOutputBuffer(id),decoder.getOutputFormat(id));
                        } finally { decoder.releaseOutputBuffer(id,false); }
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                        stalled = 0;
                    } else if (++stalled > 500) throw new IOException("Декодер не отвечает");
                }
            }
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            if (d.size >= 1600) sink.accept(d.buffer,d.size);
        } finally {
            if (decoder != null) decoder.release();
            extractor.release();
        }
    }

    private void read(ByteBuffer b, MediaFormat f) throws Exception {
        b.order(ByteOrder.LITTLE_ENDIAN);
        int rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        int channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
        int encoding = f.getInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT);
        boolean floats = encoding == AudioFormat.ENCODING_PCM_FLOAT;
        if ((!floats && encoding != AudioFormat.ENCODING_PCM_16BIT) || rate < 4000 || channels < 1 || channels > 32)
            throw new IOException("Используйте WAV PCM16, MP3 или AAC");
        while (b.remaining() >= channels * (floats ? 4 : 2)) {
            double frame = 0;
            for (int c = 0; c < channels; c++) frame += floats ? b.getFloat() * 32767 : b.getShort();
            sum += frame / channels;
            count++;
            phase += 16000;
            if (phase < rate) continue;
            short sample = (short)Math.max(-32768, Math.min(32767, sum/count));
            sum = count = 0;
            while (phase >= rate) {
                phase -= rate;
                buffer[size++] = sample;
                if (size == buffer.length) split();
            }
        }
    }

    private void split() throws Exception {
        // Prefer a quiet 80 ms boundary over slicing straight through a word.
        long best = Long.MAX_VALUE;
        int split = size;
        for (int i = size - 1280; i >= 13*16000; i -= 640) {
            long energy = 0;
            for (int j = i; j < i + 1280; j++) energy += buffer[j] * buffer[j];
            if (energy < best) { best = energy; split = i + 640; }
        }
        sink.accept(buffer,split);
        System.arraycopy(buffer,split,buffer,0,size-split);
        size -= split;
    }
}
