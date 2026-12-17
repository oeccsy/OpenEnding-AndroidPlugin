using System;

namespace Oeccsy.BleLab
{
    /// <summary>
    /// 시험용 데이터를 만들고, 받은 데이터가 깨지지 않았는지 검사하는 클래스.
    /// </summary>
    public static class BleLabPayload
    {
        // 머리: 번호 4바이트 + 전체 길이 4바이트 + 체크섬 4바이트 + 에코 표시 4바이트
        public const int HeaderSize = 16;

        private const int SequenceOffset = 0;
        private const int LengthOffset = 4;
        private const int ChecksumOffset = 8;
        private const int EchoOffset = 12;
        private const int EchoMark = 1;

        public static byte[] Create(int sequence, int size)
        {
            int length = Math.Max(size, HeaderSize);
            byte[] data = new byte[length];

            for (int i = HeaderSize; i < length; i++)
            {
                data[i] = (byte)(i * 31 + sequence);
            }

            WriteInt(data, SequenceOffset, sequence);
            WriteInt(data, LengthOffset, length);
            WriteInt(data, ChecksumOffset, CalculateChecksum(data));

            return data;
        }

        public static bool IsValid(byte[] data)
        {
            if (data.Length < HeaderSize) return false;
            if (ReadInt(data, LengthOffset) != data.Length) return false;

            return ReadInt(data, ChecksumOffset) == CalculateChecksum(data);
        }

        public static int ReadSequence(byte[] data) => ReadInt(data, SequenceOffset);
        public static bool IsEcho(byte[] data) => ReadInt(data, EchoOffset) == EchoMark;

        // 체크섬은 머리를 빼고 계산하므로 표시를 바꿔도 검사가 깨지지 않는다
        public static void MarkEcho(byte[] data) => WriteInt(data, EchoOffset, EchoMark);

        private static int CalculateChecksum(byte[] data)
        {
            int checksum = 17;

            for (int i = HeaderSize; i < data.Length; i++)
            {
                checksum = unchecked(checksum * 31 + data[i]);
            }

            return checksum;
        }

        private static void WriteInt(byte[] data, int offset, int value) => Buffer.BlockCopy(BitConverter.GetBytes(value), 0, data, offset, sizeof(int));
        private static int ReadInt(byte[] data, int offset) => BitConverter.ToInt32(data, offset);
    }
}
