#include <vulkan/vulkan.h>
#include <cstdint>
#include <cstring>
#include <algorithm>
#include <vector>
#include <memory>
#include <mutex>
#include <atomic>
#include <stdexcept>
#ifdef TS_HOST_JNI
#include "host-bitmap.h"
#elif defined(__ANDROID__)
#include <jni.h>
#include <android/bitmap.h>
#include <android/log.h>
#endif

namespace ts {
#include "filter.inc"
static void check(VkResult result) {
    if (result != VK_SUCCESS) throw std::runtime_error("Vulkan call failed");
}
struct Pass {
    int32_t op, w, h, side;
    float args[16];
};
static_assert(sizeof(Pass) == 80);
constexpr int STRIDE = 17;
constexpr int MAX_TABLE_WORDS = 48*256 + 16384;
struct Surface {
    VkImage image{};
    VkImageView view{};
    VkDeviceMemory memory{};
};
class Engine {
    VkInstance instance{};
    VkPhysicalDevice gpu{};
    VkPhysicalDeviceMemoryProperties memory{};
    VkDevice device{};
    VkQueue queue{};
    VkCommandPool pool{};
    VkCommandBuffer cmd{};
    VkDescriptorSetLayout bindings{};
    VkDescriptorPool descriptors{};
    VkDescriptorSet sets[2]{};
    VkPipelineLayout layout{};
    VkPipeline pipelines[21]{};
    VkFence ready{};
    VkBuffer buffer{};
    VkDeviceMemory shared{};
    uint32_t* mapped = nullptr;
    Surface surfaces[2];
    int width = 0, height = 0;
    const bool bytes;
    int outputOffset = 0;
    bool generator = false;
    bool joinSpace = false, uploadedSecond = false;
    static constexpr int MAX_PASSES = 48;
    static constexpr VkFormat format = VK_FORMAT_R16G16B16A16_SFLOAT;
    VkPhysicalDeviceProperties properties{};
    VkDeviceMemory allocate(const VkMemoryRequirements& req, VkMemoryPropertyFlags flags) {
        VkMemoryAllocateInfo info{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
        info.allocationSize = req.size;
        for (uint32_t i = 0; i < memory.memoryTypeCount; i++) {
            if (!(req.memoryTypeBits & (1u << i))) continue;
            if ((memory.memoryTypes[i].propertyFlags & flags) != flags) continue;
            info.memoryTypeIndex = i;
            VkDeviceMemory mem{};
            check(vkAllocateMemory(device, &info, nullptr, &mem));
            return mem;
        }
        throw std::runtime_error("No suitable memory");
    }

    void discard() {
        if (!device) return;
        if (mapped) vkUnmapMemory(device, shared);
        mapped = nullptr;
        vkDestroyBuffer(device, buffer, nullptr);
        vkFreeMemory(device, shared, nullptr);
        buffer = {}; shared = {};
        for (auto& s : surfaces) {
            vkDestroyImageView(device, s.view, nullptr);
            vkDestroyImage(device, s.image, nullptr);
            vkFreeMemory(device, s.memory, nullptr);
            s = {};
        }
        width = height = 0;
    }
    void resize(int w, int h, bool needsJoin) {
        if (w == width && h == height && (!needsJoin || joinSpace)) return;
        discard();
        // For a generated secondary texture the transfer space is reused
        // after the upload barrier, with two packed half pairs per pixel.
        joinSpace = needsJoin;
        const uint32_t words = bytes ? 2*w*h + (joinSpace ? MAX_TABLE_WORDS+w*h : 256*MAX_PASSES)
                                     : w*h*(joinSpace ? 2 : 1);
        VkBufferCreateInfo buf{VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO};
        buf.size = words * 4;
        buf.usage = VK_BUFFER_USAGE_STORAGE_BUFFER_BIT;
        if (buf.size > properties.limits.maxStorageBufferRange ||
            uint32_t(std::max(w,h)) > properties.limits.maxImageDimension2D)
            throw std::runtime_error("Unsupported dimensions");
        check(vkCreateBuffer(device, &buf, nullptr, &buffer));
        VkMemoryRequirements req{};
        vkGetBufferMemoryRequirements(device, buffer, &req);
        shared = allocate(req, VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
        check(vkBindBufferMemory(device, buffer, shared, 0));
        void* pointer = nullptr;
        check(vkMapMemory(device, shared, 0, buf.size, 0, &pointer));
        mapped = static_cast<uint32_t*>(pointer);
        VkDescriptorImageInfo images[2]{};
        for (int i=0; !bytes && i<2; i++) {
            Surface& s = surfaces[i];
            VkImageCreateInfo a{VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO};
            a.imageType = VK_IMAGE_TYPE_2D;
            a.format = format;
            a.extent = {uint32_t(w),uint32_t(h),1};
            a.mipLevels = 1; a.arrayLayers = 1; a.samples = VK_SAMPLE_COUNT_1_BIT;
            a.tiling = VK_IMAGE_TILING_OPTIMAL;
            a.usage = VK_IMAGE_USAGE_STORAGE_BIT;
            check(vkCreateImage(device, &a, nullptr, &s.image));
            vkGetImageMemoryRequirements(device, s.image, &req);
            s.memory = allocate(req, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
            check(vkBindImageMemory(device, s.image, s.memory, 0));
            VkImageViewCreateInfo view{VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
            view.image = s.image;
            view.viewType = VK_IMAGE_VIEW_TYPE_2D;
            view.format = format;
            view.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT,0,1,0,1};
            check(vkCreateImageView(device, &view, nullptr, &s.view));
            images[i].imageView = s.view;
            images[i].imageLayout = VK_IMAGE_LAYOUT_GENERAL;
        }
        VkDescriptorBufferInfo data{buffer,0,buf.size};
        for (int i=0; i<(bytes ? 1 : 2); ++i) {
            VkWriteDescriptorSet writes[3]{};
            for (int n=bytes ? 2 : 0; n<3; ++n) {
                auto& x = writes[n];
                x.sType = VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET;
                x.dstSet = sets[i]; x.dstBinding = n;
                x.descriptorCount = 1;
                x.descriptorType = n<2 ? VK_DESCRIPTOR_TYPE_STORAGE_IMAGE : VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
                if (n<2) x.pImageInfo = images + (i^n);
                else x.pBufferInfo = &data;
            }
            vkUpdateDescriptorSets(device, bytes ? 1 : 3, writes+(bytes ? 2 : 0), 0, nullptr);
        }
        width = w; height = h;
    }

public:
    explicit Engine(bool exact): bytes(exact) {}
    bool bytePath() const { return bytes; }
    Engine(const Engine&) = delete;
    Engine& operator=(const Engine&) = delete;
    const char* name() const {return properties.deviceName;}
    ~Engine() {
        if (device) {
            vkDeviceWaitIdle(device);
            vkDestroyFence(device, ready, nullptr);
            vkDestroyCommandPool(device, pool, nullptr);
            for (VkPipeline pipeline : pipelines) vkDestroyPipeline(device, pipeline, nullptr);
            vkDestroyPipelineLayout(device, layout, nullptr);
            vkDestroyDescriptorPool(device, descriptors, nullptr);
            vkDestroyDescriptorSetLayout(device, bindings, nullptr);
            discard();
            vkDestroyDevice(device, nullptr);
        }
        vkDestroyInstance(instance, nullptr);
    }

    void init() {
        VkApplicationInfo app{VK_STRUCTURE_TYPE_APPLICATION_INFO};
        app.apiVersion = VK_API_VERSION_1_0;
        app.pApplicationName = "TouchSensor";
        VkInstanceCreateInfo inst{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
        inst.pApplicationInfo = &app;
        check(vkCreateInstance(&inst,nullptr,&instance));
        uint32_t count=0, queueIndex=0;
        check(vkEnumeratePhysicalDevices(instance,&count,nullptr));
        std::vector<VkPhysicalDevice> devices(count);
        check(vkEnumeratePhysicalDevices(instance,&count,devices.data()));
        for (auto dev:devices) {
            VkFormatProperties f{};
            vkGetPhysicalDeviceFormatProperties(dev,format,&f);
            if (!bytes && !(f.optimalTilingFeatures & VK_FORMAT_FEATURE_STORAGE_IMAGE_BIT)) continue;
            VkPhysicalDeviceProperties caps{};
            vkGetPhysicalDeviceProperties(dev,&caps);
#ifdef __ANDROID__
            if (caps.deviceType == VK_PHYSICAL_DEVICE_TYPE_CPU) continue;
#endif
            uint32_t n=0;
            vkGetPhysicalDeviceQueueFamilyProperties(dev,&n,nullptr);
            std::vector<VkQueueFamilyProperties> families(n);
            vkGetPhysicalDeviceQueueFamilyProperties(dev,&n,families.data());
            for(uint32_t i=0;i<n;++i) if(families[i].queueFlags & VK_QUEUE_COMPUTE_BIT) {
                gpu=dev; queueIndex=i; properties=caps; break;
            }
            if(gpu) break;
        }
        if (!gpu) throw std::runtime_error("No compatible compute device");
        vkGetPhysicalDeviceMemoryProperties(gpu,&memory);
        float priority=1;
        VkDeviceQueueCreateInfo q{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
        q.queueFamilyIndex=queueIndex; q.queueCount=1; q.pQueuePriorities=&priority;
        VkDeviceCreateInfo dc{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
        dc.queueCreateInfoCount=1; dc.pQueueCreateInfos=&q;
        check(vkCreateDevice(gpu,&dc,nullptr,&device));
        vkGetDeviceQueue(device,queueIndex,0,&queue);
        VkCommandPoolCreateInfo cp{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
        cp.queueFamilyIndex=queueIndex;
        cp.flags=VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;
        check(vkCreateCommandPool(device,&cp,nullptr,&pool));
        VkCommandBufferAllocateInfo command{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
        command.commandPool=pool;
        command.commandBufferCount=1;
        check(vkAllocateCommandBuffers(device,&command,&cmd));
        VkFenceCreateInfo fence{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
        check(vkCreateFence(device,&fence,nullptr,&ready));
        VkDescriptorSetLayoutBinding bind[3]{};
        for (uint32_t n=0;n<3;n++)
            bind[n]={n,n<2 ? VK_DESCRIPTOR_TYPE_STORAGE_IMAGE : VK_DESCRIPTOR_TYPE_STORAGE_BUFFER,1,
                     VK_SHADER_STAGE_COMPUTE_BIT,nullptr};
        VkDescriptorSetLayoutCreateInfo dl{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO};
        dl.bindingCount=bytes ? 1 : 3; dl.pBindings=bind+(bytes ? 2 : 0);
        check(vkCreateDescriptorSetLayout(device,&dl,nullptr,&bindings));
        VkDescriptorPoolSize sizes[]={{VK_DESCRIPTOR_TYPE_STORAGE_IMAGE,4},{VK_DESCRIPTOR_TYPE_STORAGE_BUFFER,2}};
        VkDescriptorPoolCreateInfo dpool{VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
        dpool.poolSizeCount=bytes ? 1 : 2;
        dpool.pPoolSizes=sizes+(bytes ? 1 : 0);
        dpool.maxSets=bytes ? 1 : 2;
        check(vkCreateDescriptorPool(device,&dpool,nullptr,&descriptors));
        VkDescriptorSetLayout both[]={bindings,bindings};
        VkDescriptorSetAllocateInfo alloc{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
        alloc.descriptorPool=descriptors; alloc.descriptorSetCount=dpool.maxSets; alloc.pSetLayouts=both;
        check(vkAllocateDescriptorSets(device,&alloc,sets));
        VkPushConstantRange range{VK_SHADER_STAGE_COMPUTE_BIT,0,sizeof(Pass)};
        VkPipelineLayoutCreateInfo pl{VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO};
        pl.setLayoutCount=1; pl.pSetLayouts=&bindings;
        pl.pushConstantRangeCount=1; pl.pPushConstantRanges=&range;
        check(vkCreatePipelineLayout(device,&pl,nullptr,&layout));
    }

    VkPipeline kernel(int op) {
        // Byte mode is one small integer program. FP16 programs are compiled
        // only if the current graph actually uses the corresponding operation.
        const int index=bytes ? 2 : op>=21 ? op-5 : op;
        if (index<0 || index>20) throw std::runtime_error("Unknown kernel");
        auto& pipeline=pipelines[index];
        if (pipeline) return pipeline;
        VkShaderModule module{};
        VkShaderModuleCreateInfo sm{VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO};
        sm.codeSize=kernels[index].size;
        sm.pCode=kernels[index].words;
        check(vkCreateShaderModule(device,&sm,nullptr,&module));
        VkComputePipelineCreateInfo pc{VK_STRUCTURE_TYPE_COMPUTE_PIPELINE_CREATE_INFO};
        pc.layout=layout;
        pc.stage.sType=VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO;
        pc.stage.stage=VK_SHADER_STAGE_COMPUTE_BIT;
        pc.stage.module=module;
        pc.stage.pName="main";
        VkResult result=vkCreateComputePipelines(device,VK_NULL_HANDLE,1,&pc,nullptr,&pipeline);
        vkDestroyShaderModule(device,module,nullptr);
        check(result);
        return pipeline;
    }
    // The caller holds the shared device lock. Never retain any client pixel pointer.
    bool upload(const uint8_t* bytes, int stride, int w, int h, bool exact, bool needsJoin=false) {
        if (exact!=this->bytes || w<1 || h<1 || w>8192 || h>8192 || int64_t(w)*h>8388608 || stride<w*4) return false;
        generator = bytes==nullptr;
        if (generator && exact) return false;
        uploadedSecond = false;
        resize(w,h,needsJoin);
        if (generator) return true;
        for (int y=0;y<h;y++) {
            auto* src=bytes+stride*y;
            if (exact) for (int x=0;x<w;x++) if (src[4*x+3]!=255) return false;
            std::memcpy(mapped+y*w,src,w*4);
        }
        return true;
    }
    bool uploadSecond(const uint8_t* data, int stride) {
        if (!data || !joinSpace || stride < width*4) return false;
        int base=bytes ? 2*width*height+MAX_TABLE_WORDS : width*height;
        for (int y=0; y<height; ++y) {
            const uint8_t* row=data+stride*y;
            if (bytes) for(int x=0;x<width;x++) if (row[4*x+3]!=255) return false;
            std::memcpy(mapped+base+y*width,row,width*4);
        }
        uploadedSecond = true;
        return true;
    }
    void execute(const float* parameters,int passes,const uint32_t* lut,int entries,bool exact) {
        if (bytes!=exact || (!bytes && entries) || passes<1 || passes>MAX_PASSES || entries<0 || entries>(joinSpace ? MAX_TABLE_WORDS : MAX_PASSES*256))
            throw std::runtime_error("Invalid command count");
        if (entries) std::memcpy(mapped+2*width*height,lut,size_t(entries)*4);
        outputOffset = bytes && (passes&1) ? width*height : 0;
        check(vkResetCommandBuffer(cmd,0));
        VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
        begin.flags=VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
        check(vkBeginCommandBuffer(cmd,&begin));
        VkImageMemoryBarrier init[2]{};
        for(int i=0;!bytes && i<2;i++) {
            init[i].sType=VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER;
            init[i].oldLayout=VK_IMAGE_LAYOUT_UNDEFINED;
            init[i].newLayout=VK_IMAGE_LAYOUT_GENERAL;
            init[i].dstAccessMask=VK_ACCESS_SHADER_READ_BIT|VK_ACCESS_SHADER_WRITE_BIT;
            init[i].srcQueueFamilyIndex=init[i].dstQueueFamilyIndex=VK_QUEUE_FAMILY_IGNORED;
            init[i].image=surfaces[i].image;
            init[i].subresourceRange={VK_IMAGE_ASPECT_COLOR_BIT,0,1,0,1};
        }
        constexpr auto compute=VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT;
        if (!bytes) vkCmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT,compute,0,0,nullptr,0,nullptr,2,init);
        VkPipeline selected{};
        const int count=bytes ? passes : passes+2;
        int slot = generator ? 1 : 0;
        bool generatedSecond = false, pendingUpload = uploadedSecond;
        for (int i=generator ? 1 : 0;i<count;i++) {
            Pass pc{0,width,height,slot,{}};
            if (!bytes && i>passes) pc.op=1;
            else if (bytes || i>0) {
                auto* p=parameters+(bytes ? i : i-1)*STRIDE;
                bool source=generator && i==1;
                if (!(p[0]>=2 && p[0]<=23)) throw std::runtime_error("Invalid filter operation");
                pc.op=int(p[0]);
                std::copy(p+1,p+STRIDE,pc.args);
                if (bytes && pc.op==19) {
                    if (!pendingUpload || !(pc.args[0]>=0 && pc.args[0]+16384<=entries))
                        throw std::runtime_error("Invalid blend table");
                    pc.args[1]=MAX_TABLE_WORDS;
                    pendingUpload=false;
                } else if (bytes || source || pc.op < 19) {
                    if (!(pc.op>=(source ? 16 : bytes ? 2 : 3) && pc.op<=(source ? 18 : bytes ? 5 : 15)))
                        throw std::runtime_error("Invalid filter operation");
                } else if (!joinSpace) {
                    throw std::runtime_error("No secondary texture");
                } else if (pc.op>=21) {
                    if (generatedSecond || pendingUpload) throw std::runtime_error("Repeated secondary source");
                    generatedSecond=true;
                } else {
                    if (!generatedSecond && !pendingUpload) throw std::runtime_error("Missing secondary source");
                    pc.side=generatedSecond ? 1 : 0;
                    generatedSecond=false;
                    pendingUpload=false;
                }
                if (pc.op==2 && !(pc.args[0]>=0 && pc.args[0]+256<=entries))
                    throw std::runtime_error("Invalid LUT");
            }
            VkPipeline next=kernel(pc.op);
            if (next!=selected) {
                vkCmdBindPipeline(cmd,VK_PIPELINE_BIND_POINT_COMPUTE,next);
                selected=next;
            }
            vkCmdBindDescriptorSets(cmd,VK_PIPELINE_BIND_POINT_COMPUTE,layout,0,1,&sets[bytes ? 0 : slot],0,nullptr);
            vkCmdPushConstants(cmd,layout,VK_SHADER_STAGE_COMPUTE_BIT,0,sizeof(pc),&pc);
            vkCmdDispatch(cmd,(width+7)/8,(height+7)/8,1);
            if (pc.op<21) slot^=1; // a procedural auxiliary pass leaves the main image in place
            VkMemoryBarrier sync{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
            sync.srcAccessMask=VK_ACCESS_SHADER_WRITE_BIT;
            sync.dstAccessMask=i==count-1 ? VK_ACCESS_HOST_READ_BIT :
                (VK_ACCESS_SHADER_READ_BIT | VK_ACCESS_SHADER_WRITE_BIT);
            vkCmdPipelineBarrier(cmd,compute,i==count-1 ? VK_PIPELINE_STAGE_HOST_BIT:compute,0,1,&sync,0,nullptr,0,nullptr);
        }
        check(vkEndCommandBuffer(cmd));
        VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        submit.commandBufferCount=1; submit.pCommandBuffers=&cmd;
        check(vkResetFences(device,1,&ready));
        check(vkQueueSubmit(queue,1,&submit,ready));
        check(vkWaitForFences(device,1,&ready,VK_TRUE,UINT64_MAX));
    }
    void download(uint8_t* bytes, int stride) const {
        for (int y=0;y<height;y++)
            std::memcpy(bytes+stride*y,mapped+outputOffset+y*width,width*4);
    }
};
} // namespace ts
#if defined(__ANDROID__) || defined(TS_HOST_JNI)
namespace {
std::mutex guard;
// The Vulkan loader may already be gone when global C++ destructors run.
// Explicit ownership under guard allows deterministic trim and JNI unload.
ts::Engine* shared=nullptr;
void destroy() {
    delete shared;
    shared=nullptr;
}
bool failed[2]={};
std::atomic_bool trimPending{false};
struct FinishDispatch {
    ~FinishDispatch() {
        if (trimPending.exchange(false)) destroy();
    }
};
struct Pixels {
    JNIEnv* env; jobject bitmap;
    void* data = nullptr;
    Pixels(JNIEnv* env, jobject bitmap): env(env), bitmap(bitmap) {
        if(AndroidBitmap_lockPixels(env,bitmap,&data)) data=nullptr;
    }
    ~Pixels(){ if(data) AndroidBitmap_unlockPixels(env,bitmap); }
};
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_nodeframe_mobile_GpuChain_dispatch(JNIEnv* e,jclass,jobject src,jobject second,jobject dst,
                                            jfloatArray steps,jintArray table,jboolean exact) {
    std::lock_guard<std::mutex> lock(guard);
    FinishDispatch releaseIfNeeded;
    if(failed[exact!=0]) return e->NewStringUTF("");
    AndroidBitmapInfo a{},b{},other{};
    if(AndroidBitmap_getInfo(e,dst,&b) || b.format!=ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        b.stride<b.width*4 || (!src && exact)) return nullptr;
    if(src && (AndroidBitmap_getInfo(e,src,&a) || a.width!=b.width || a.height!=b.height ||
        a.format!=b.format)) return nullptr;
    try {
        if(second && (AndroidBitmap_getInfo(e,second,&other) || other.width!=b.width ||
                      other.height!=b.height || other.format!=b.format)) return nullptr;
        int count=e->GetArrayLength(steps), entries=e->GetArrayLength(table);
        if(count<=0 || count%ts::STRIDE || count>48*ts::STRIDE || entries>ts::MAX_TABLE_WORDS) return nullptr;
        std::vector<float> cmds(count);
        std::vector<jint> lut(entries);
        e->GetFloatArrayRegion(steps,0,count,cmds.data());
        if(entries) e->GetIntArrayRegion(table,0,entries,lut.data());
        if(shared && shared->bytePath()!=bool(exact)) destroy();
        if(!shared) {
            auto initializing=std::make_unique<ts::Engine>(exact);
            initializing->init();
            shared=initializing.release();
        }
        bool join=second!=nullptr;
        if(!exact) for (int i=0;i<count;i+=ts::STRIDE) join|=cmds[i]>=19;
        if(!src) {
            if(!shared->upload(nullptr,b.stride,b.width,b.height,exact,join)) return nullptr;
        } else {
            Pixels input(e,src);
            if(!input.data || !shared->upload(static_cast<uint8_t*>(input.data),a.stride,a.width,a.height,exact,join))
                return nullptr;
        }
        if(second) {
            Pixels pixels(e,second);
            if(!pixels.data || !shared->uploadSecond(static_cast<uint8_t*>(pixels.data),other.stride)) return nullptr;
        }
        shared->execute(cmds.data(),count/ts::STRIDE,reinterpret_cast<uint32_t*>(lut.data()),entries,exact);
        {
            Pixels output(e,dst);
            if(!output.data) return nullptr;
            shared->download(static_cast<uint8_t*>(output.data),b.stride);
        }
        return e->NewStringUTF(shared->name());
    } catch(const std::exception& ex) {
        __android_log_print(ANDROID_LOG_WARN,"TouchSensor","Vulkan disabled: %s",ex.what());
        destroy();
        failed[exact!=0]=true;
        return e->NewStringUTF("");
    }
}
extern "C" JNIEXPORT void JNICALL
Java_com_nodeframe_mobile_GpuChain_trimNative(JNIEnv*,jclass) {
    // An Android trim callback must not wait for a render fence on the UI thread.
    trimPending.store(true);
    std::unique_lock<std::mutex> lock(guard,std::try_to_lock);
    if(lock.owns_lock() && trimPending.exchange(false)) destroy();
}
extern "C" JNIEXPORT void JNICALL JNI_OnUnload(JavaVM*, void*) {
    std::lock_guard<std::mutex> lock(guard);
    destroy();
}
#endif
