"""Execute the kernel no-clobber primitive used by the Android JNI adapter."""
from pathlib import Path
import subprocess
import shutil
import sys
import pytest

ROOT = Path(__file__).resolve().parents[1]
CXX = shutil.which('g++') or shutil.which('clang++')

@pytest.mark.skipif(sys.platform != 'linux' or CXX is None, reason='Linux C++ toolchain required')
@pytest.mark.parametrize('unsupported', [False, True])
def test_atomic_rename_no_replace(tmp_path, unsupported):
    source = (ROOT/'TMessagesProj/jni/utilities.cpp').read_text()
    helper = source.split('static int plugin_rename_no_replace(', 1)[1].split('extern "C"', 1)[0]
    test = tmp_path/'probe.cpp'
    test.write_text('''
#include <sys/syscall.h>
#include <fcntl.h>
#include <cerrno>
#include <unistd.h>
#include <fstream>
#include <string>
#include <cassert>
''' + ('#undef __NR_renameat2\n' if unsupported else '') +
'static int plugin_rename_no_replace('+helper+'''
static std::string read(const char *p) {std::ifstream in(p);std::string value;in >> value;return value;}
int main(int argc,char **argv) {
    std::string d(argv[1]);std::string src=d+"/stage",dst=d+"/target";
    std::ofstream(src)<<"candidate";std::ofstream(dst)<<"unrelated";
    int result=plugin_rename_no_replace(src.c_str(),dst.c_str());
#ifdef __NR_renameat2
    assert(result == EEXIST);assert(read(dst.c_str())=="unrelated"&&read(src.c_str())=="candidate");
    assert(unlink(dst.c_str())==0);
    assert(plugin_rename_no_replace(src.c_str(),dst.c_str())==0);
    assert(access(src.c_str(),F_OK)!=0&&read(dst.c_str())=="candidate");
#else
    assert(result==ENOSYS);assert(read(dst.c_str())=="unrelated"&&read(src.c_str())=="candidate");
#endif
}
''')
    binary=tmp_path/'probe'
    subprocess.run([CXX,'-std=c++17',str(test),'-o',str(binary)],check=True,timeout=30)
    subprocess.run([str(binary),str(tmp_path)],check=True,timeout=30)
