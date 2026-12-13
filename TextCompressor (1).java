import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Lossless text compression and decompression using Huffman coding.
 *
 * Compile:    javac -encoding UTF-8 TextCompressor.java
 * Compress:   java TextCompressor compress   input.txt  output.huf
 * Decompress: java TextCompressor decompress output.huf restored.txt
 */
public class TextCompressor {

    // ---------- Huffman tree ----------

    private static class Node implements Comparable<Node> {
        final int freq;       // symbol frequency (for an internal node: sum of its children's frequencies)
        final int minSymbol;  // smallest symbol in this subtree, used to break ties deterministically
        final int symbol;     // the symbol itself (leaves only; -1 for internal nodes)
        final Node left, right;

        Node(int symbol, int freq) {                 // leaf node
            this.symbol = symbol;
            this.freq = freq;
            this.minSymbol = symbol;
            this.left = null;
            this.right = null;
        }

        Node(Node left, Node right) {                // internal node
            this.symbol = -1;
            this.freq = left.freq + right.freq;
            this.minSymbol = Math.min(left.minSymbol, right.minSymbol);
            this.left = left;
            this.right = right;
        }

        boolean isLeaf() {
            return left == null;
        }

        @Override
        public int compareTo(Node other) {
            if (freq != other.freq) return Integer.compare(freq, other.freq);
            return Integer.compare(minSymbol, other.minSymbol);
        }
    }

    /** Builds the Huffman tree from a frequency table. Returns null for empty input. */
    private static Node buildTree(int[] freq) {
        PriorityQueue<Node> queue = new PriorityQueue<>();
        for (int s = 0; s < 256; s++) {
            if (freq[s] > 0) queue.add(new Node(s, freq[s]));
        }
        if (queue.isEmpty()) return null;

        while (queue.size() > 1) {
            Node a = queue.poll();                   // the two rarest nodes
            Node b = queue.poll();
            queue.add(new Node(a, b));               // merge them into one
        }
        return queue.poll();                         // the last remaining node is the root
    }

    /** Walks the tree: a left edge adds bit 0, a right edge adds bit 1. */
    private static void buildCodes(Node node, String path, String[] codes) {
        if (node.isLeaf()) {
            codes[node.symbol] = path.isEmpty() ? "0" : path;   // special case: only one distinct symbol
            return;
        }
        buildCodes(node.left, path + '0', codes);
        buildCodes(node.right, path + '1', codes);
    }

    // ---------- Compression ----------

    public static void compress(Path input, Path output) throws IOException {
        byte[] data = Files.readAllBytes(input);

        // 1. Count how often each byte occurs
        int[] freq = new int[256];
        for (byte b : data) freq[b & 0xFF]++;

        // 2. Build the tree and the code table
        Node root = buildTree(freq);
        String[] codes = new String[256];
        if (root != null) buildCodes(root, "", codes);

        try (DataOutputStream out = new DataOutputStream(
                new BufferedOutputStream(Files.newOutputStream(output)))) {

            // 3. Header: original size and frequency table
            out.writeLong(data.length);
            int distinct = 0;
            for (int f : freq) if (f > 0) distinct++;
            out.writeShort(distinct);
            for (int s = 0; s < 256; s++) {
                if (freq[s] > 0) {
                    out.writeByte(s);
                    out.writeInt(freq[s]);
                }
            }

            // 4. Body: the codes of all symbols, packed bit by bit
            BitWriter bits = new BitWriter(out);
            for (byte b : data) {
                for (char c : codes[b & 0xFF].toCharArray()) {
                    bits.writeBit(c == '1');
                }
            }
            bits.flush();
        }
    }

    // ---------- Decompression ----------

    public static void decompress(Path input, Path output) throws IOException {
        try (DataInputStream in = new DataInputStream(
                new BufferedInputStream(Files.newInputStream(input)))) {

            // 1. Read the header and restore the frequency table
            long originalSize = in.readLong();
            int distinct = in.readUnsignedShort();
            int[] freq = new int[256];
            for (int i = 0; i < distinct; i++) {
                int symbol = in.readUnsignedByte();
                freq[symbol] = in.readInt();
            }

            // 2. Rebuild exactly the same tree as during compression
            Node root = buildTree(freq);

            try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(output))) {
                if (root == null) return;            // empty file

                if (root.isLeaf()) {                 // the file contained only one kind of byte
                    for (long i = 0; i < originalSize; i++) out.write(root.symbol);
                    return;
                }

                // 3. Read bits and walk down the tree until a leaf is reached
                BitReader bits = new BitReader(in);
                for (long i = 0; i < originalSize; i++) {
                    Node node = root;
                    while (!node.isLeaf()) {
                        node = bits.readBit() ? node.right : node.left;
                    }
                    out.write(node.symbol);
                }
            }
        }
    }

    // ---------- Bit-level writing and reading ----------

    private static class BitWriter {
        private final OutputStream out;
        private int buffer = 0;
        private int count = 0;

        BitWriter(OutputStream out) {
            this.out = out;
        }

        void writeBit(boolean bit) throws IOException {
            buffer = (buffer << 1) | (bit ? 1 : 0);
            if (++count == 8) {                      // a full byte is ready
                out.write(buffer);
                buffer = 0;
                count = 0;
            }
        }

        void flush() throws IOException {            // pad and write the last partial byte
            if (count > 0) {
                out.write(buffer << (8 - count));
                buffer = 0;
                count = 0;
            }
        }
    }

    private static class BitReader {
        private final InputStream in;
        private int buffer = 0;
        private int count = 0;

        BitReader(InputStream in) {
            this.in = in;
        }

        boolean readBit() throws IOException {
            if (count == 0) {                        // load the next byte
                int next = in.read();
                if (next == -1) throw new EOFException("Unexpected end of file");
                buffer = next;
                count = 8;
            }
            count--;
            return ((buffer >> count) & 1) == 1;
        }
    }

    // ---------- Command-line entry point ----------

    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.out.println("Usage:");
            System.out.println("  java TextCompressor compress   <input.txt> <output.huf>");
            System.out.println("  java TextCompressor decompress <input.huf> <output.txt>");
            return;
        }

        Path in = Paths.get(args[1]);
        Path out = Paths.get(args[2]);

        if (args[0].equals("compress")) {
            compress(in, out);
            printStats(in, out);
        } else if (args[0].equals("decompress")) {
            decompress(in, out);
            System.out.println("File restored: " + out);
        } else {
            System.out.println("Unknown command: " + args[0]);
        }
    }

    private static void printStats(Path original, Path packed) throws IOException {
        long before = Files.size(original);
        long after = Files.size(packed);
        double saved = before == 0 ? 0 : 100.0 * (before - after) / before;
        System.out.printf("Original: %d bytes, compressed: %d bytes, saved: %.1f%%%n", before, after, saved);
    }
}
