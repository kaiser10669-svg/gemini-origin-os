package com.kaiserdev.geminitrigger;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import android.content.Context;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * On-device ONNX UNet compatibility patcher for Android ARM64 ONNX Runtime:
 *
 * Realistic Vision 5.1 INT8 ONNX uses ConvInteger(10) with (UINT8 activation, INT8 weight),
 * whereas onnxruntime-android ARM64 builds reject mixed (UINT8, INT8) ConvInteger(10).
 *
 * Strategy (zero re-download of the 860 MB weight blob!):
 * 1. Runs a 1 ms in-memory ONNX probe to check whether ConvInteger(UINT8, UINT8) works natively.
 * 2. If YES (fast 8-bit NEON path, 0 MB extra RAM, bit-for-bit identical math):
 *    Shifts the 97 ConvInteger INT8 weights -> UINT8 via crash-safe in-place XOR 0x80
 *    with w_zero_point = UINT8(128): (w + 128) - 128 == w!
 *    Emits unet/model_u8.onnx (1.89 MB) and marks unet/.conv_u8_v1.
 * 3. If NO (universal fallback on any ORT build):
 *    Leaves model_int8.onnx.data untouched and rewrites the 97 ConvInteger subgraphs into
 *    DequantizeLinear(w_s8, w_scale, w_zp) -> Conv(x_fp32, w_fp32) in unet/model_deq.onnx
 *    (loaded with NO_OPT so weights dequantize on the fly without folding to 2.2 GB RAM).
 */
public final class OnnxUnetCompatPatcher {

    private static final String TAG = "OnnxUnetPatcher";

    public static final class PreparedUnet {
        public final File modelFile;
        public final boolean disableGraphOpt;
        public final String modeTag;

        PreparedUnet(File modelFile, boolean disableGraphOpt, String modeTag) {
            this.modelFile = modelFile;
            this.disableGraphOpt = disableGraphOpt;
            this.modeTag = modeTag;
        }
    }

    private OnnxUnetCompatPatcher() {
    }

    public static void cleanupPatchedFiles(Context context) {
        File unetDir = new File(AiModelManager.getModelsDir(context), "ultra/unet");
        String[] names = new String[]{
                "model_u8.onnx", "model_u8.onnx.tmp",
                "model_deq.onnx", "model_deq.onnx.tmp",
                ".conv_u8_v1", ".conv_u8_progress"
        };
        for (String n : names) {
            File f = new File(unetDir, n);
            if (f.exists()) {
                f.delete();
            }
        }
    }

    public static boolean needsFirstTimePatch(Context context) {
        File unetDir = new File(AiModelManager.getModelsDir(context), "ultra/unet");
        File marker = new File(unetDir, ".conv_u8_v1");
        File u8Model = new File(unetDir, "model_u8.onnx");
        File deqModel = new File(unetDir, "model_deq.onnx");
        if (marker.exists() && u8Model.exists() && u8Model.length() > 100_000L) {
            return false;
        }
        if (deqModel.exists() && deqModel.length() > 100_000L) {
            return false;
        }
        return true;
    }

    public static PreparedUnet prepareCompatibleUnet(Context context, OrtEnvironment env) throws Exception {
        File origModel = AiModelManager.getModelFile(context, AiModelManager.ULTRA_UNET_ONNX);
        File dataFile = AiModelManager.getModelFile(context, AiModelManager.ULTRA_UNET_DATA);
        File unetDir = origModel.getParentFile();

        File marker = new File(unetDir, ".conv_u8_v1");
        File u8Model = new File(unetDir, "model_u8.onnx");
        File deqModel = new File(unetDir, "model_deq.onnx");

        // Fast path: already patched cleanly on a previous run
        if (marker.exists() && u8Model.exists() && u8Model.length() > 100_000L) {
            return new PreparedUnet(u8Model, false, "conv_u8_cached");
        }
        if (!marker.exists() && !new File(unetDir, ".conv_u8_progress").exists()
                && deqModel.exists() && deqModel.length() > 100_000L) {
            return new PreparedUnet(deqModel, true, "deq_conv_cached");
        }

        boolean u8Supported = probeConvIntegerU8U8(env);
        Log.i(TAG, "Runtime probe ConvInteger(UINT8, UINT8) supported = " + u8Supported);

        if (u8Supported) {
            patchToConvIntegerU8(origModel, dataFile, u8Model, marker, new File(unetDir, ".conv_u8_progress"));
            return new PreparedUnet(u8Model, false, "conv_u8_fresh");
        } else {
            patchToDequantizeConv(origModel, deqModel);
            return new PreparedUnet(deqModel, true, "deq_conv_fresh");
        }
    }

    /**
     * Builds a tiny ~200-byte valid ONNX graph with one ConvInteger(UINT8, UINT8) node
     * and tests both session creation AND execution in ~1 ms.
     */
    private static boolean probeConvIntegerU8U8(OrtEnvironment env) {
        OrtSession sess = null;
        OrtSession.SessionOptions opts = null;
        OnnxTensor tx = null, txz = null;
        OrtSession.Result res = null;
        try {
            byte[] probeModel = buildConvIntegerU8ProbeOnnx();
            opts = new OrtSession.SessionOptions();
            opts.setIntraOpNumThreads(1);
            opts.setInterOpNumThreads(1);
            sess = env.createSession(probeModel, opts);

            tx = OnnxTensor.createTensor(env, ByteBuffer.wrap(new byte[]{(byte) 130}),
                    new long[]{1, 1, 1, 1}, ai.onnxruntime.OnnxJavaType.UINT8);
            txz = OnnxTensor.createTensor(env, ByteBuffer.wrap(new byte[]{(byte) 128}),
                    new long[]{}, ai.onnxruntime.OnnxJavaType.UINT8);
            Map<String, OnnxTensor> in = new HashMap<String, OnnxTensor>(2);
            in.put("x", tx);
            in.put("xz", txz);
            res = sess.run(in);
            return res != null && res.size() > 0;
        } catch (Throwable t) {
            Log.w(TAG, "ConvInteger(UINT8, UINT8) probe failed: " + t.getMessage());
            return false;
        } finally {
            if (res != null) try { res.close(); } catch (Throwable ignored) {}
            if (tx != null) try { tx.close(); } catch (Throwable ignored) {}
            if (txz != null) try { txz.close(); } catch (Throwable ignored) {}
            if (sess != null) try { sess.close(); } catch (Throwable ignored) {}
            if (opts != null) try { opts.close(); } catch (Throwable ignored) {}
        }
    }

    private static byte[] buildConvIntegerU8ProbeOnnx() {
        // NodeProto: ConvInteger(x, w, xz, wz) -> y
        ByteArrayOutputStream node = new ByteArrayOutputStream();
        writeStringField(node, 1, "x");
        writeStringField(node, 1, "w");
        writeStringField(node, 1, "xz");
        writeStringField(node, 1, "wz");
        writeStringField(node, 2, "y");
        writeStringField(node, 3, "probe_ci");
        writeStringField(node, 4, "ConvInteger");

        // Initializer w: UINT8 [1,1,1,1] raw={0x81}
        ByteArrayOutputStream initW = new ByteArrayOutputStream();
        writeVarintField(initW, 1, 1);
        writeVarintField(initW, 1, 1);
        writeVarintField(initW, 1, 1);
        writeVarintField(initW, 1, 1);
        writeVarintField(initW, 2, 2); // UINT8
        writeStringField(initW, 8, "w");
        writeBytesField(initW, 9, new byte[]{(byte) 0x81});

        // Initializer wz: UINT8 scalar [] int32_data=[128]
        ByteArrayOutputStream initWz = new ByteArrayOutputStream();
        writeVarintField(initWz, 2, 2); // UINT8
        writeBytesField(initWz, 5, encodeVarint(128));
        writeStringField(initWz, 8, "wz");

        // GraphProto
        ByteArrayOutputStream graph = new ByteArrayOutputStream();
        writeBytesField(graph, 1, node.toByteArray());
        writeStringField(graph, 2, "probe_graph");
        writeBytesField(graph, 5, initW.toByteArray());
        writeBytesField(graph, 5, initWz.toByteArray());
        writeBytesField(graph, 11, buildValueInfo("x", 2, new long[]{1, 1, 1, 1}));
        writeBytesField(graph, 11, buildValueInfo("xz", 2, new long[]{}));
        writeBytesField(graph, 12, buildValueInfo("y", 6, new long[]{1, 1, 1, 1})); // INT32

        // OperatorSetIdProto: domain="", version=18
        ByteArrayOutputStream opset = new ByteArrayOutputStream();
        writeVarintField(opset, 2, 18);

        // ModelProto
        ByteArrayOutputStream model = new ByteArrayOutputStream();
        writeVarintField(model, 1, 8); // ir_version=8
        writeBytesField(model, 7, graph.toByteArray());
        writeBytesField(model, 8, opset.toByteArray());
        return model.toByteArray();
    }

    private static byte[] buildValueInfo(String name, int elemType, long[] dims) {
        ByteArrayOutputStream shape = new ByteArrayOutputStream();
        for (long d : dims) {
            ByteArrayOutputStream dim = new ByteArrayOutputStream();
            writeVarintField(dim, 1, d);
            writeBytesField(shape, 1, dim.toByteArray());
        }
        ByteArrayOutputStream tensorType = new ByteArrayOutputStream();
        writeVarintField(tensorType, 1, elemType);
        writeBytesField(tensorType, 2, shape.toByteArray());

        ByteArrayOutputStream typeProto = new ByteArrayOutputStream();
        writeBytesField(typeProto, 1, tensorType.toByteArray());

        ByteArrayOutputStream vi = new ByteArrayOutputStream();
        writeStringField(vi, 1, name);
        writeBytesField(vi, 2, typeProto.toByteArray());
        return vi.toByteArray();
    }

    // ==================== PATH A: ConvInteger(INT8 -> UINT8) ====================

    private static void patchToConvIntegerU8(
            File origModel,
            File dataFile,
            File outModel,
            File markerFile,
            File progressFile
    ) throws Exception {
        byte[] modelBytes = readAllBytes(origModel);

        // Locate GraphProto (field 7) inside ModelProto
        int[] graphSpan = findFieldSpan(modelBytes, 0, modelBytes.length, 7);
        if (graphSpan == null) {
            throw new IllegalStateException("UNet ModelProto missing GraphProto");
        }
        int gStart = graphSpan[1];
        int gEnd = graphSpan[2];

        // Pass 1: Collect all ConvInteger weight & zero-point initializer names
        Set<String> convWeightNames = new HashSet<String>(128);
        Set<String> convZpNames = new HashSet<String>(128);
        int pos = gStart;
        while (pos < gEnd) {
            int fStart = pos;
            long tag = readVarint(modelBytes, pos);
            pos += varintLen(modelBytes, pos);
            int fnum = (int) (tag >>> 3);
            int wtype = (int) (tag & 7);
            int valEnd = skipValue(modelBytes, pos, wtype);
            if (fnum == 1 && wtype == 2) {
                int len = (int) readVarint(modelBytes, pos);
                int vStart = pos + varintLen(modelBytes, pos);
                ParsedNode pn = parseNode(modelBytes, vStart, vStart + len);
                if ("ConvInteger".equals(pn.opType) && pn.inputs.size() >= 4) {
                    convWeightNames.add(pn.inputs.get(1));
                    convZpNames.add(pn.inputs.get(3));
                }
            }
            pos = valEnd;
            if (pos <= fStart) break;
        }
        Log.i(TAG, "Found ConvInteger weights=" + convWeightNames.size() + ", zps=" + convZpNames.size());

        // Pass 2: Rewrite GraphProto initializers (INT8 -> UINT8, zp 0 -> 128) and collect external weight spans
        ByteArrayOutputStream newGraph = new ByteArrayOutputStream((gEnd - gStart) + 1024);
        List<long[]> weightSpans = new ArrayList<long[]>(convWeightNames.size());

        pos = gStart;
        while (pos < gEnd) {
            int fStart = pos;
            long tag = readVarint(modelBytes, pos);
            pos += varintLen(modelBytes, pos);
            int fnum = (int) (tag >>> 3);
            int wtype = (int) (tag & 7);
            int valEnd = skipValue(modelBytes, pos, wtype);

            if (fnum == 5 && wtype == 2) {
                int len = (int) readVarint(modelBytes, pos);
                int vStart = pos + varintLen(modelBytes, pos);
                String tName = readTensorName(modelBytes, vStart, vStart + len);
                if (convWeightNames.contains(tName)) {
                    long[] span = readTensorExternalSpan(modelBytes, vStart, vStart + len);
                    if (span == null) {
                        throw new IllegalStateException("Expected external data for weight " + tName);
                    }
                    weightSpans.add(span);
                    byte[] rewritten = rewriteTensorDataType(modelBytes, vStart, vStart + len, 2, false);
                    writeBytesField(newGraph, 5, rewritten);
                } else if (convZpNames.contains(tName)) {
                    byte[] rewritten = rewriteTensorDataType(modelBytes, vStart, vStart + len, 2, true);
                    writeBytesField(newGraph, 5, rewritten);
                } else {
                    newGraph.write(modelBytes, fStart, valEnd - fStart);
                }
            } else {
                newGraph.write(modelBytes, fStart, valEnd - fStart);
            }
            pos = valEnd;
        }

        // Write updated ModelProto atomically
        ByteArrayOutputStream newModel = new ByteArrayOutputStream(modelBytes.length + 1024);
        newModel.write(modelBytes, 0, graphSpan[0]);
        writeBytesField(newModel, 7, newGraph.toByteArray());
        newModel.write(modelBytes, gEnd, modelBytes.length - gEnd);

        File tmpModel = new File(outModel.getAbsolutePath() + ".tmp");
        writeAllBytes(tmpModel, newModel.toByteArray());
        if (outModel.exists()) outModel.delete();
        if (!tmpModel.renameTo(outModel)) {
            throw new IllegalStateException("Failed to rename " + tmpModel.getName());
        }

        // Sort weight spans deterministically by file offset for crash-safe sequential XOR
        Collections.sort(weightSpans, new Comparator<long[]>() {
            @Override
            public int compare(long[] a, long[] b) {
                return Long.compare(a[0], b[0]);
            }
        });

        int startIdx = readProgressInt(progressFile);
        if (startIdx < weightSpans.size()) {
            long tXor = System.currentTimeMillis();
            byte[] buf = new byte[1024 * 1024]; // 1 MB chunk buffer
            RandomAccessFile raf = new RandomAccessFile(dataFile, "rw");
            try {
                for (int i = startIdx; i < weightSpans.size(); i++) {
                    long offset = weightSpans.get(i)[0];
                    long remaining = weightSpans.get(i)[1];
                    long cursor = offset;
                    while (remaining > 0L) {
                        int chunk = (int) Math.min(buf.length, remaining);
                        raf.seek(cursor);
                        raf.readFully(buf, 0, chunk);
                        for (int j = 0; j < chunk; j++) {
                            buf[j] = (byte) (buf[j] ^ 0x80);
                        }
                        raf.seek(cursor);
                        raf.write(buf, 0, chunk);
                        cursor += chunk;
                        remaining -= chunk;
                    }
                    writeProgressInt(progressFile, i + 1);
                }
                raf.getFD().sync();
            } finally {
                try { raf.close(); } catch (Throwable ignored) {}
            }
            Log.i(TAG, "XOR-shifted " + (weightSpans.size() - startIdx) + " ConvInteger weights to UINT8 in "
                    + (System.currentTimeMillis() - tXor) + " ms");
        }

        writeAllBytes(markerFile, "OK\n".getBytes(StandardCharsets.UTF_8));
        if (progressFile.exists()) progressFile.delete();
    }

    // ==================== PATH B: UNIVERSAL FALLBACK (DequantizeLinear + Conv) ====================

    private static void patchToDequantizeConv(File origModel, File outModel) throws Exception {
        byte[] modelBytes = readAllBytes(origModel);
        int[] graphSpan = findFieldSpan(modelBytes, 0, modelBytes.length, 7);
        if (graphSpan == null) {
            throw new IllegalStateException("UNet ModelProto missing GraphProto");
        }
        int gStart = graphSpan[1];
        int gEnd = graphSpan[2];

        // Pass 1: Parse all nodes with byte spans
        List<ParsedNode> nodes = new ArrayList<ParsedNode>(6000);
        Map<String, Integer> producerOf = new HashMap<String, Integer>(8000);
        Map<String, List<Integer>> consumersOf = new HashMap<String, List<Integer>>(8000);

        int pos = gStart;
        while (pos < gEnd) {
            int fStart = pos;
            long tag = readVarint(modelBytes, pos);
            pos += varintLen(modelBytes, pos);
            int fnum = (int) (tag >>> 3);
            int wtype = (int) (tag & 7);
            int valEnd = skipValue(modelBytes, pos, wtype);
            if (fnum == 1 && wtype == 2) {
                int len = (int) readVarint(modelBytes, pos);
                int vStart = pos + varintLen(modelBytes, pos);
                ParsedNode pn = parseNode(modelBytes, vStart, vStart + len);
                pn.rawStart = vStart;
                pn.rawEnd = vStart + len;
                int idx = nodes.size();
                nodes.add(pn);
                for (String o : pn.outputs) {
                    if (!o.isEmpty()) producerOf.put(o, idx);
                }
                for (String inp : pn.inputs) {
                    if (!inp.isEmpty()) {
                        List<Integer> list = consumersOf.get(inp);
                        if (list == null) {
                            list = new ArrayList<Integer>(2);
                            consumersOf.put(inp, list);
                        }
                        list.add(idx);
                    }
                }
            }
            pos = valEnd;
            if (pos <= fStart) break;
        }

        // Identify all 97 ConvInteger subgraphs to rewrite
        Set<Integer> dropNodes = new HashSet<Integer>(400);
        Map<Integer, byte[][]> replaceConv = new HashMap<Integer, byte[][]>(128);
        Set<Integer> candidateDql = new HashSet<Integer>(128);

        for (int i = 0; i < nodes.size(); i++) {
            ParsedNode ci = nodes.get(i);
            if (!"ConvInteger".equals(ci.opType) || ci.inputs.size() < 4 || ci.outputs.isEmpty()) continue;

            String xQ = ci.inputs.get(0);
            String wS8 = ci.inputs.get(1);
            String wZp = ci.inputs.get(3);
            Integer dqlIdx = producerOf.get(xQ);
            if (dqlIdx == null) continue;
            ParsedNode dql = nodes.get(dqlIdx);
            if (dql.inputs.isEmpty() || dql.outputs.size() < 2) continue;
            String xFp32 = dql.inputs.get(0);
            String xScale = dql.outputs.get(1);

            List<Integer> ciCons = consumersOf.get(ci.outputs.get(0));
            if (ciCons == null || ciCons.isEmpty()) continue;
            int castIdx = ciCons.get(0);
            ParsedNode castNode = nodes.get(castIdx);
            if (!"Cast".equals(castNode.opType) || castNode.outputs.isEmpty()) continue;
            String castOut = castNode.outputs.get(0);

            List<Integer> castCons = consumersOf.get(castOut);
            if (castCons == null || castCons.isEmpty()) continue;
            int mulOutIdx = castCons.get(0);
            ParsedNode mulOut = nodes.get(mulOutIdx);
            if (!"Mul".equals(mulOut.opType) || mulOut.inputs.size() < 2 || mulOut.outputs.isEmpty()) continue;

            String combScale = mulOut.inputs.get(0).equals(castOut) ? mulOut.inputs.get(1) : mulOut.inputs.get(0);
            Integer scaleMulIdx = producerOf.get(combScale);
            if (scaleMulIdx == null) continue;
            ParsedNode scaleMul = nodes.get(scaleMulIdx);
            if (!"Mul".equals(scaleMul.opType) || scaleMul.inputs.size() < 2) continue;
            String wScale = scaleMul.inputs.get(0).equals(xScale) ? scaleMul.inputs.get(1) : scaleMul.inputs.get(0);

            String yScaled = mulOut.outputs.get(0);
            String wFp32Name = wS8 + "_deq_fp32";

            // Node 1: DequantizeLinear(wS8, wScale, wZp) -> wFp32Name
            ByteArrayOutputStream deqNode = new ByteArrayOutputStream();
            writeStringField(deqNode, 1, wS8);
            writeStringField(deqNode, 1, wScale);
            writeStringField(deqNode, 1, wZp);
            writeStringField(deqNode, 2, wFp32Name);
            writeStringField(deqNode, 3, ci.name + "_deq");
            writeStringField(deqNode, 4, "DequantizeLinear");

            // Node 2: Conv(xFp32, wFp32Name) -> yScaled, copying all attributes (field 5) verbatim from ci!
            ByteArrayOutputStream convNode = new ByteArrayOutputStream();
            writeStringField(convNode, 1, xFp32);
            writeStringField(convNode, 1, wFp32Name);
            writeStringField(convNode, 2, yScaled);
            writeStringField(convNode, 3, ci.name + "_fp32");
            writeStringField(convNode, 4, "Conv");
            copyNodeAttributes(modelBytes, ci.rawStart, ci.rawEnd, convNode);

            replaceConv.put(i, new byte[][]{deqNode.toByteArray(), convNode.toByteArray()});
            dropNodes.add(castIdx);
            dropNodes.add(mulOutIdx);
            dropNodes.add(scaleMulIdx);
            candidateDql.add(dqlIdx);
        }

        // Drop a DynamicQuantizeLinear ONLY if ALL consumers of its 3 outputs were dropped/replaced
        for (Integer dqlIdx : candidateDql) {
            ParsedNode dql = nodes.get(dqlIdx);
            boolean stillUsed = false;
            for (String o : dql.outputs) {
                List<Integer> cons = consumersOf.get(o);
                if (cons == null) continue;
                for (Integer c : cons) {
                    if (!dropNodes.contains(c) && !replaceConv.containsKey(c)) {
                        stillUsed = true;
                        break;
                    }
                }
                if (stillUsed) break;
            }
            if (!stillUsed) {
                dropNodes.add(dqlIdx);
            }
        }

        Log.i(TAG, "Rewriting " + replaceConv.size() + " ConvInteger subgraphs -> DequantizeLinear+Conv (dropped "
                + dropNodes.size() + " dead nodes)");

        // Pass 2: Emit rewritten GraphProto
        ByteArrayOutputStream newGraph = new ByteArrayOutputStream(gEnd - gStart);
        int nodeIdx = 0;
        pos = gStart;
        while (pos < gEnd) {
            int fStart = pos;
            long tag = readVarint(modelBytes, pos);
            pos += varintLen(modelBytes, pos);
            int fnum = (int) (tag >>> 3);
            int wtype = (int) (tag & 7);
            int valEnd = skipValue(modelBytes, pos, wtype);
            if (fnum == 1 && wtype == 2) {
                int cur = nodeIdx++;
                byte[][] rep = replaceConv.get(cur);
                if (rep != null) {
                    writeBytesField(newGraph, 1, rep[0]);
                    writeBytesField(newGraph, 1, rep[1]);
                } else if (!dropNodes.contains(cur)) {
                    newGraph.write(modelBytes, fStart, valEnd - fStart);
                }
            } else {
                newGraph.write(modelBytes, fStart, valEnd - fStart);
            }
            pos = valEnd;
        }

        ByteArrayOutputStream newModel = new ByteArrayOutputStream(modelBytes.length);
        newModel.write(modelBytes, 0, graphSpan[0]);
        writeBytesField(newModel, 7, newGraph.toByteArray());
        newModel.write(modelBytes, gEnd, modelBytes.length - gEnd);

        File tmpModel = new File(outModel.getAbsolutePath() + ".tmp");
        writeAllBytes(tmpModel, newModel.toByteArray());
        if (outModel.exists()) outModel.delete();
        if (!tmpModel.renameTo(outModel)) {
            throw new IllegalStateException("Failed to rename " + tmpModel.getName());
        }
    }

    // ==================== MINIMAL PROTOBUF WIRE HELPERS ====================

    private static final class ParsedNode {
        String opType = "";
        String name = "";
        final List<String> inputs = new ArrayList<String>(4);
        final List<String> outputs = new ArrayList<String>(2);
        int rawStart;
        int rawEnd;
    }

    private static ParsedNode parseNode(byte[] buf, int start, int end) {
        ParsedNode pn = new ParsedNode();
        int pos = start;
        while (pos < end) {
            long tag = readVarint(buf, pos);
            pos += varintLen(buf, pos);
            int fnum = (int) (tag >>> 3);
            int wtype = (int) (tag & 7);
            if (wtype == 2) {
                int len = (int) readVarint(buf, pos);
                pos += varintLen(buf, pos);
                if (fnum == 1) pn.inputs.add(new String(buf, pos, len, StandardCharsets.UTF_8));
                else if (fnum == 2) pn.outputs.add(new String(buf, pos, len, StandardCharsets.UTF_8));
                else if (fnum == 3) pn.name = new String(buf, pos, len, StandardCharsets.UTF_8);
                else if (fnum == 4) pn.opType = new String(buf, pos, len, StandardCharsets.UTF_8);
                pos += len;
            } else {
                pos = skipValue(buf, pos, wtype);
            }
        }
        return pn;
    }

    private static void copyNodeAttributes(byte[] buf, int start, int end, ByteArrayOutputStream out) {
        int pos = start;
        while (pos < end) {
            int fStart = pos;
            long tag = readVarint(buf, pos);
            pos += varintLen(buf, pos);
            int fnum = (int) (tag >>> 3);
            int wtype = (int) (tag & 7);
            int valEnd = skipValue(buf, pos, wtype);
            if (fnum == 5 && wtype == 2) {
                out.write(buf, fStart, valEnd - fStart);
            }
            pos = valEnd;
        }
    }

    private static String readTensorName(byte[] buf, int start, int end) {
        int pos = start;
        while (pos < end) {
            long tag = readVarint(buf, pos);
            pos += varintLen(buf, pos);
            int fnum = (int) (tag >>> 3);
            int wtype = (int) (tag & 7);
            if (fnum == 8 && wtype == 2) {
                int len = (int) readVarint(buf, pos);
                pos += varintLen(buf, pos);
                return new String(buf, pos, len, StandardCharsets.UTF_8);
            }
            pos = skipValue(buf, pos, wtype);
        }
        return "";
    }

    private static long[] readTensorExternalSpan(byte[] buf, int start, int end) {
        long offset = -1L;
        long length = -1L;
        int pos = start;
        while (pos < end) {
            long tag = readVarint(buf, pos);
            pos += varintLen(buf, pos);
            int fnum = (int) (tag >>> 3);
            int wtype = (int) (tag & 7);
            if (fnum == 13 && wtype == 2) {
                int len = (int) readVarint(buf, pos);
                pos += varintLen(buf, pos);
                String k = "", v = "";
                int kp = pos, kEnd = pos + len;
                while (kp < kEnd) {
                    long kt = readVarint(buf, kp);
                    kp += varintLen(buf, kp);
                    int kf = (int) (kt >>> 3);
                    int kw = (int) (kt & 7);
                    if (kw == 2) {
                        int kl = (int) readVarint(buf, kp);
                        kp += varintLen(buf, kp);
                        String s = new String(buf, kp, kl, StandardCharsets.UTF_8);
                        if (kf == 1) k = s;
                        else if (kf == 2) v = s;
                        kp += kl;
                    } else {
                        kp = skipValue(buf, kp, kw);
                    }
                }
                if ("offset".equals(k)) offset = Long.parseLong(v);
                else if ("length".equals(k)) length = Long.parseLong(v);
                pos += len;
            } else {
                pos = skipValue(buf, pos, wtype);
            }
        }
        if (offset >= 0L && length > 0L) {
            return new long[]{offset, length};
        }
        return null;
    }

    private static byte[] rewriteTensorDataType(
            byte[] buf, int start, int end, int newDataType, boolean setScalarInt32To128
    ) {
        ByteArrayOutputStream out = new ByteArrayOutputStream((end - start) + 8);
        int pos = start;
        while (pos < end) {
            int fStart = pos;
            long tag = readVarint(buf, pos);
            pos += varintLen(buf, pos);
            int fnum = (int) (tag >>> 3);
            int wtype = (int) (tag & 7);
            int valEnd = skipValue(buf, pos, wtype);
            if (fnum == 2 && wtype == 0) {
                writeVarintField(out, 2, newDataType);
            } else if (setScalarInt32To128 && fnum == 5) {
                // Replace packed/unpacked int32_data [0] -> packed [128] (0x80 0x01)
                writeBytesField(out, 5, encodeVarint(128));
            } else {
                out.write(buf, fStart, valEnd - fStart);
            }
            pos = valEnd;
        }
        return out.toByteArray();
    }

    private static int[] findFieldSpan(byte[] buf, int start, int end, int targetField) {
        int pos = start;
        while (pos < end) {
            int fStart = pos;
            long tag = readVarint(buf, pos);
            pos += varintLen(buf, pos);
            int fnum = (int) (tag >>> 3);
            int wtype = (int) (tag & 7);
            if (fnum == targetField && wtype == 2) {
                int len = (int) readVarint(buf, pos);
                int vStart = pos + varintLen(buf, pos);
                return new int[]{fStart, vStart, vStart + len};
            }
            pos = skipValue(buf, pos, wtype);
        }
        return null;
    }

    private static long readVarint(byte[] buf, int pos) {
        long res = 0L;
        int shift = 0;
        while (pos < buf.length) {
            int b = buf[pos++] & 0xFF;
            res |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) break;
            shift += 7;
        }
        return res;
    }

    private static int varintLen(byte[] buf, int pos) {
        int n = 0;
        while (pos + n < buf.length) {
            int b = buf[pos + n] & 0xFF;
            n++;
            if ((b & 0x80) == 0) break;
        }
        return n;
    }

    private static int skipValue(byte[] buf, int pos, int wtype) {
        if (wtype == 0) return pos + varintLen(buf, pos);
        if (wtype == 1) return pos + 8;
        if (wtype == 2) {
            int len = (int) readVarint(buf, pos);
            return pos + varintLen(buf, pos) + len;
        }
        if (wtype == 5) return pos + 4;
        throw new IllegalStateException("Unsupported protobuf wireType=" + wtype);
    }

    private static byte[] encodeVarint(long v) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(10);
        writeRawVarint(out, v);
        return out.toByteArray();
    }

    private static void writeRawVarint(ByteArrayOutputStream out, long v) {
        long val = v;
        while ((val & ~0x7FL) != 0L) {
            out.write((int) ((val & 0x7FL) | 0x80L));
            val >>>= 7;
        }
        out.write((int) val);
    }

    private static void writeVarintField(ByteArrayOutputStream out, int fieldNum, long v) {
        writeRawVarint(out, ((long) fieldNum << 3));
        writeRawVarint(out, v);
    }

    private static void writeStringField(ByteArrayOutputStream out, int fieldNum, String s) {
        writeBytesField(out, fieldNum, s.getBytes(StandardCharsets.UTF_8));
    }

    private static void writeBytesField(ByteArrayOutputStream out, int fieldNum, byte[] data) {
        writeRawVarint(out, ((long) fieldNum << 3) | 2L);
        writeRawVarint(out, data.length);
        out.write(data, 0, data.length);
    }

    private static byte[] readAllBytes(File f) throws Exception {
        byte[] out = new byte[(int) f.length()];
        FileInputStream fis = new FileInputStream(f);
        try {
            int off = 0;
            while (off < out.length) {
                int r = fis.read(out, off, out.length - off);
                if (r < 0) break;
                off += r;
            }
        } finally {
            fis.close();
        }
        return out;
    }

    private static void writeAllBytes(File f, byte[] data) throws Exception {
        FileOutputStream fos = new FileOutputStream(f);
        try {
            fos.write(data);
            fos.flush();
        } finally {
            fos.close();
        }
    }

    private static int readProgressInt(File f) {
        if (!f.exists()) return 0;
        try {
            String s = new String(readAllBytes(f), StandardCharsets.UTF_8).trim();
            return Math.max(0, Integer.parseInt(s));
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static void writeProgressInt(File f, int idx) {
        try {
            writeAllBytes(f, String.valueOf(idx).getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
        }
    }
}
