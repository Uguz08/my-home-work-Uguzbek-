Text Compressor & Decompressor

A simple lossless text compressor and decompressor written in Java. It uses Huffman coding: frequent bytes get short bit codes, and rare bytes get longer ones. The original file can always be restored exactly.

Features

• Lossless: the decompressed file is identical to the original.
• Works with any file, including UTF-8 text.
• Simple command-line interface.
• No external libraries, only the Java standard library.
• Shows the original size, the compressed size, and the percentage saved.

How It Works

1. Count how often each byte appears in the file.
2. Build a Huffman tree. Repeatedly merge the two rarest nodes until one root remains.
3. Assign codes. Walk the tree: a left edge adds 0, a right edge adds 1.
4. Write a header (original size and frequency table), then the code for every byte, packed into bytes.

To decompress, the program rebuilds the same tree from the stored frequencies. It reads bits starting at the root and writes a symbol each time it reaches a leaf.

Example: ABRACADABRA

The word has 11 bytes, which is 88 bits in plain form. With Huffman codes, the body needs 23 bits (the header is not counted).

Symbol	Frequency	Code
A	5	0
B	2	110
R	2	10
C	1	1110
D	1	1111

Requirements

• Java 8 or newer
• A terminal or command prompt

Build

javac -encoding UTF-8 TextCompressor.java

Usage

Compress a file:

java TextCompressor compress input.txt output.huf

Decompress a file:

java TextCompressor decompress output.huf restored.txt

Check that the round trip is lossless:

diff input.txt restored.txt     # Linux / macOS
fc input.txt restored.txt       # Windows

No output means the files are identical.

Compressed File Format

Part	Size	Content
Original size	8 bytes	Number of bytes in the original file (long)
Distinct count	2 bytes	Number of different byte values (unsigned short)
Frequency table	5 bytes per value	1 byte value followed by its 4-byte frequency (int)
Body	variable	Huffman codes packed into bytes, last byte padded with zeros

Numbers are written in big-endian order with DataOutputStream.

Limitations

• Works on bytes, not characters. A non-ASCII character such as Cyrillic in UTF-8 takes two or more bytes, and each byte is coded separately.
• The header adds fixed overhead, so very small files can become larger.
• The frequency table is stored directly. Canonical Huffman codes would make the header smaller.
• Compression reads the whole input file into memory.
• Random or already-compressed data will not get smaller.

Possible Improvements

• Count frequencies per Unicode character instead of per byte.
• Use canonical Huffman codes to shrink the header.
• Combine Huffman coding with LZ77 to get DEFLATE-style compression.
• Stream large files instead of loading them fully into memory.

Project Structure

.
├── TextCompressor.java
└── README.md