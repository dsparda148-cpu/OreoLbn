package com.lbnstudio.app
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
class GgufModelFilesTest{
 @Test fun acceptsVersionsOneToThree(){for(v in 1..3){val f=File.createTempFile("lbn-gguf",".tmp");try{f.writeBytes(byteArrayOf(0x47,0x47,0x55,0x46,v.toByte(),0,0,0));assertEquals(v,GgufModelFiles.readHeader(f))}finally{f.delete()}}}
 @Test fun rejectsInvalidHeader(){val f=File.createTempFile("lbn-gguf",".tmp");try{f.writeBytes(byteArrayOf(1,2,3,4,3,0,0,0));assertThrows(IllegalArgumentException::class.java){GgufModelFiles.readHeader(f)};f.writeBytes(byteArrayOf(0x47,0x47,0x55,0x46,4,0,0,0));assertThrows(IllegalArgumentException::class.java){GgufModelFiles.readHeader(f)}}finally{f.delete()}}
}
